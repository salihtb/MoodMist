package com.example.app2.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.app2.R
import com.example.app2.network.NetworkManager
import com.example.app2.screens.demoSongs
import kotlinx.coroutines.*
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.SpotifyAppRemote

/**
 * Background service for tracking Spotify songs and sending mood updates to server.
 * This service runs when the app is in background and ensures song changes are detected.
 */
class SpotifyTrackingService : Service() {
    
    companion object {
        const val CHANNEL_ID = "SpotifyTrackingChannel"
        const val NOTIFICATION_ID = 2
        const val ACTION_START = "START_TRACKING"
        const val ACTION_STOP = "STOP_TRACKING"
        
        private const val CLIENT_ID = "YOUR_SPOTIFY_CLIENT_ID"
        private const val REDIRECT_URI = "com.example.mypulse://callback"
        
        var isRunning = false
        var currentTrackId: String? = null
        var currentTrackName: String? = null
        
        fun start(context: Context) {
            if (!isRunning) {
                val intent = Intent(context, SpotifyTrackingService::class.java).apply {
                    action = ACTION_START
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }
        
        fun stop(context: Context) {
            val intent = Intent(context, SpotifyTrackingService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
    
    private var spotifyAppRemote: SpotifyAppRemote? = null
    private var pollingJob: Job? = null
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var lastSentTrackId: String? = null
    
    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }
    
    override fun onBind(intent: Intent?): IBinder? = null
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startTracking()
            ACTION_STOP -> stopTracking()
        }
        return START_STICKY
    }
    
    private fun startTracking() {
        if (isRunning) return
        
        isRunning = true
        
        // Start foreground with notification
        val notification = createNotification("Connecting to Spotify...")
        startForeground(NOTIFICATION_ID, notification)
        
        Log.d("SpotifyTracking", "=== SPOTIFY TRACKING SERVICE STARTED ===")
        
        connectToSpotify()
    }
    
    private fun connectToSpotify() {
        val connectionParams = ConnectionParams.Builder(CLIENT_ID)
            .setRedirectUri(REDIRECT_URI)
            .showAuthView(false)
            .build()
        
        SpotifyAppRemote.connect(this, connectionParams, object : Connector.ConnectionListener {
            override fun onConnected(appRemote: SpotifyAppRemote) {
                spotifyAppRemote = appRemote
                Log.d("SpotifyTracking", "Spotify connected for background tracking")
                updateNotification("🎵 Tracking active")
                startPolling()
            }
            
            override fun onFailure(throwable: Throwable) {
                Log.e("SpotifyTracking", "Spotify connection failed: ${throwable.message}")
                updateNotification("❌ Connection failed")
                // Retry after delay
                serviceScope.launch {
                    delay(5000)
                    if (isRunning) connectToSpotify()
                }
            }
        })
    }
    
    private fun startPolling() {
        pollingJob?.cancel()
        pollingJob = serviceScope.launch {
            while (isActive && isRunning) {
                try {
                    spotifyAppRemote?.playerApi?.playerState?.setResultCallback { playerState ->
                        val track = playerState.track
                        if (track != null && !playerState.isPaused) {
                            val trackId = track.uri.split(":").lastOrNull() ?: ""
                            val trackName = track.name
                            val artistName = track.artist.name
                            
                            currentTrackId = trackId
                            currentTrackName = trackName
                            
                            // Skip if demo mode is active (DemoModeService handles it)
                            if (DemoModeService.isRunning) {
                                return@setResultCallback
                            }
                            
                            // Skip demo songs (they should be handled by DemoModeService)
                            val demoTrackIds = demoSongs.map { it.trackId }
                            if (demoTrackIds.contains(trackId)) {
                                return@setResultCallback
                            }
                            
                            // Only send if track changed
                            if (trackId != lastSentTrackId) {
                                Log.d("SpotifyTracking", "New track detected: $trackName by $artistName")
                                lastSentTrackId = trackId
                                
                                updateNotification("🎵 $trackName")
                                
                                // Send to server
                                NetworkManager.updateSpotifyMood(
                                    songArtist = artistName,
                                    songTrack = trackName,
                                    songGenre = "Unknown",
                                    heartRate = null
                                ) { success, _ ->
                                    Log.d("SpotifyTracking", "Sent to server: success=$success")
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("SpotifyTracking", "Polling error: ${e.message}")
                }
                delay(2000)  // Poll every 2 seconds
            }
        }
    }
    
    private fun stopTracking() {
        Log.d("SpotifyTracking", "=== SPOTIFY TRACKING SERVICE STOPPED ===")
        pollingJob?.cancel()
        spotifyAppRemote?.let { SpotifyAppRemote.disconnect(it) }
        spotifyAppRemote = null
        isRunning = false
        lastSentTrackId = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Spotify Tracking",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Background Spotify song tracking"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }
    
    private fun createNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("MoodMist")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }
    
    private fun updateNotification(text: String) {
        val notification = createNotification(text)
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)
    }
    
    override fun onDestroy() {
        super.onDestroy()
        pollingJob?.cancel()
        spotifyAppRemote?.let { SpotifyAppRemote.disconnect(it) }
        serviceScope.cancel()
        isRunning = false
    }
}
