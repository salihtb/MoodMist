package com.example.app2.service

import android.app.*
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.app2.R
import com.example.app2.network.NetworkManager
import com.example.app2.screens.DemoSong
import com.example.app2.screens.demoSongs
import kotlinx.coroutines.*
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.SpotifyAppRemote

class DemoModeService : Service() {
    
    companion object {
        const val CHANNEL_ID = "DemoModeChannel"
        const val NOTIFICATION_ID = 1
        const val ACTION_START = "START_DEMO"
        const val ACTION_STOP = "STOP_DEMO"
        const val ACTION_SYNC = "SYNC_POSITION"  // Sync with Spotify position
        const val EXTRA_SONG_ID = "song_id"
        const val EXTRA_POSITION = "position_seconds"
        const val EXTRA_IS_PAUSED = "is_paused"
        
        private const val CLIENT_ID = "YOUR_SPOTIFY_CLIENT_ID"
        private const val REDIRECT_URI = "com.example.mypulse://callback"
        
        var isRunning = false
        var currentSongId: String? = null
        var currentSecond: Int = 0
        
        // Flag to request stop from outside the service
        @Volatile
        var shouldStop = false
        
        // Helper function to request stop from anywhere
        fun requestStop() {
            shouldStop = true
            isRunning = false
            Log.d("DemoService", "Stop requested from external source")
        }
    }
    
    private var currentSong: DemoSong? = null
    private var lastMood: String = ""
    private var isPaused: Boolean = false
    
    // Internal fallback timer for background operation
    private var timerJob: Job? = null
    private var spotifyPollingJob: Job? = null
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var lastSyncTime: Long = 0
    
    // Spotify connection for background polling
    private var spotifyAppRemote: SpotifyAppRemote? = null
    
    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val songId = intent.getStringExtra(EXTRA_SONG_ID)
                if (songId != null) {
                    startDemoMode(songId)
                }
            }
            ACTION_SYNC -> {
                val position = intent.getIntExtra(EXTRA_POSITION, 0)
                val paused = intent.getBooleanExtra(EXTRA_IS_PAUSED, false)
                syncPosition(position, paused)
            }
            ACTION_STOP -> {
                stopDemoMode()
            }
        }
        return START_STICKY
    }
    
    private fun startDemoMode(songId: String) {
        val song = demoSongs.find { it.id == songId } ?: return
        
        // Cancel previous timer
        timerJob?.cancel()
        
        currentSong = song
        currentSongId = songId
        currentSecond = 0
        lastMood = ""
        isRunning = true
        isPaused = false
        shouldStop = false  // Reset stop flag
        lastSyncTime = System.currentTimeMillis()
        
        // Start foreground with notification
        val notification = createNotification(song, 0, song.getMoodAtSecond(0))
        startForeground(NOTIFICATION_ID, notification)
        
        Log.d("DemoService", "=== DEMO SERVICE STARTED: ${song.title} (id: $songId) ===")
        
        // Send initial mood
        val initialMood = song.getMoodAtSecond(0)
        sendMoodUpdate(initialMood, 0)
        
        // Connect to Spotify for background polling
        connectToSpotify()
        
        // Start internal fallback timer (runs even when Spotify sync is not available)
        timerJob = serviceScope.launch {
            while (isActive && isRunning && !shouldStop && currentSecond < 600) {
                delay(1000)
                
                // Check if stop was requested
                if (shouldStop) {
                    Log.d("DemoService", "Stop requested - stopping fallback timer")
                    stopDemoMode()
                    return@launch
                }
                
                // Only increment if no Spotify sync received in last 3 seconds
                val timeSinceSync = System.currentTimeMillis() - lastSyncTime
                if (timeSinceSync > 3000 && !isPaused) {
                    currentSecond++
                    val song = currentSong ?: continue
                    val mood = song.getMoodAtSecond(currentSecond)
                    
                    // Log every 10 seconds
                    if (currentSecond % 10 == 0) {
                        Log.d("DemoService", "Fallback timer: ${currentSecond}s, mood: $mood")
                        updateNotification(song, currentSecond, mood)
                    }
                    
                    // Send mood update if changed
                    if (mood != lastMood) {
                        Log.d("DemoService", ">>> FALLBACK MOOD CHANGED at ${currentSecond}s: $lastMood -> $mood")
                        sendMoodUpdate(mood, currentSecond)
                    }
                }
            }
        }
    }
    
    private fun connectToSpotify() {
        val connectionParams = ConnectionParams.Builder(CLIENT_ID)
            .setRedirectUri(REDIRECT_URI)
            .showAuthView(false)
            .build()
        
        SpotifyAppRemote.connect(this, connectionParams, object : Connector.ConnectionListener {
            override fun onConnected(appRemote: SpotifyAppRemote) {
                spotifyAppRemote = appRemote
                Log.d("DemoService", "Spotify connected for background polling")
                startSpotifyPolling()
            }
            
            override fun onFailure(throwable: Throwable) {
                Log.e("DemoService", "Spotify connection failed: ${throwable.message}")
                // Will rely on fallback timer
            }
        })
    }
    
    private fun startSpotifyPolling() {
        spotifyPollingJob?.cancel()
        spotifyPollingJob = serviceScope.launch {
            while (isActive && isRunning) {
                try {
                    spotifyAppRemote?.playerApi?.playerState?.setResultCallback { playerState ->
                        val track = playerState.track
                        if (track != null) {
                            // Extract track ID from URI (format: spotify:track:XXXX)
                            val currentTrackId = track.uri.split(":").lastOrNull() ?: ""
                            val demoTrackIds = demoSongs.map { it.trackId }
                            
                            // Check if current track is our demo song
                            if (currentTrackId.isNotEmpty() && !demoTrackIds.contains(currentTrackId)) {
                                // Different song is playing - send it to server for normal mood processing
                                Log.d("DemoService", ">>> NON-DEMO SONG DETECTED: ${track.name} by ${track.artist.name}")
                                
                                // Send the new song to server for normal mood detection
                                val artist = track.artist.name
                                val trackName = track.name
                                NetworkManager.updateSpotifyMood(
                                    songArtist = artist,
                                    songTrack = trackName,
                                    songGenre = "Unknown",  // Genre not available from playerState
                                    heartRate = null,
                                    stopDemoMode = true  // Force server to exit demo mode
                                ) { success, _ ->
                                    Log.d("DemoService", "Sent non-demo song to server: success=$success")
                                }
                                
                                // Stop demo mode
                                serviceScope.launch(Dispatchers.Main) {
                                    stopDemoMode()
                                }
                                return@setResultCallback
                            }
                            
                            val positionSeconds = (playerState.playbackPosition / 1000).toInt()
                            // Use Main dispatcher to call syncPosition
                            serviceScope.launch(Dispatchers.Main) {
                                syncPosition(positionSeconds, playerState.isPaused)
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("DemoService", "Polling error: ${e.message}")
                }
                delay(1000)
            }
        }
    }
    
    private fun syncPosition(position: Int, paused: Boolean) {
        val song = currentSong ?: return
        if (!isRunning) return
        
        lastSyncTime = System.currentTimeMillis()  // Track when sync was received
        val wasPaused = isPaused
        isPaused = paused
        currentSecond = position
        
        val mood = song.getMoodAtSecond(position)
        
        // Log every 10 seconds
        if (position % 10 == 0) {
            Log.d("DemoService", "Sync: ${position}s, mood: $mood, paused: $paused")
        }
        
        // Update notification
        updateNotification(song, position, mood)
        
        // When song is paused, send signal to turn off all pins
        if (paused && !wasPaused) {
            Log.d("DemoService", ">>> SONG PAUSED - Sending pause signal to turn off pins")
            sendMoodUpdate("paused", position, isPaused = true)
            lastMood = ""  // Reset so mood is sent again when resumed
        }
        // When resumed, send current mood
        else if (!paused && wasPaused) {
            Log.d("DemoService", ">>> SONG RESUMED at ${position}s - mood: $mood")
            sendMoodUpdate(mood, position, isPaused = false)
        }
        // Normal mood change while playing
        else if (!paused && mood != lastMood) {
            Log.d("DemoService", ">>> MOOD CHANGED at ${position}s: $lastMood -> $mood")
            sendMoodUpdate(mood, position, isPaused = false)
        }
    }
    
    private fun sendMoodUpdate(mood: String, position: Int, isPaused: Boolean = false) {
        if (!isPaused) {
            lastMood = mood
        }
        val song = currentSong ?: return
        
        NetworkManager.sendDemoMood(
            mood = mood,
            songId = song.id,
            currentSecond = position,
            isPaused = isPaused
        ) { success, _ ->
            Log.d("DemoService", "Server response: success=$success")
        }
    }
    
    private fun stopDemoMode() {
        timerJob?.cancel()
        spotifyPollingJob?.cancel()
        spotifyAppRemote?.let { SpotifyAppRemote.disconnect(it) }
        spotifyAppRemote = null
        isRunning = false
        currentSongId = null
        currentSong = null
        lastMood = ""
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Demo Mode",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Demo mode timer notification"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }
    
    private fun createNotification(song: DemoSong, second: Int, mood: String): Notification {
        val stopIntent = Intent(this, DemoModeService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 0, stopIntent, 
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        
        val statusText = if (isPaused) "⏸️ ${second}s - $mood" else "▶️ ${second}s - $mood"
        
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Demo: ${song.title}")
            .setContentText(statusText)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .addAction(R.drawable.ic_launcher_foreground, "Stop", stopPendingIntent)
            .setOngoing(true)
            .build()
    }
    
    private fun updateNotification(song: DemoSong, second: Int, mood: String) {
        val notification = createNotification(song, second, mood)
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)
    }
    
    override fun onBind(intent: Intent?): IBinder? = null
    
    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
    }
}

