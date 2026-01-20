package com.example.app2.spotify

import android.content.Context
import android.util.Base64
import android.util.Log
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.SpotifyAppRemote
import com.spotify.protocol.types.Track
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import com.example.app2.openai.OpenAIService
import com.example.app2.openai.ChatCompletionRequest
import com.example.app2.openai.Message
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import kotlinx.coroutines.*

class SpotifyManager(
    private val context: Context,
    private val onStatusChanged: (String) -> Unit,
    private val onMoodDetected: (String) -> Unit,
    private val onSongChanged: (String) -> Unit,
    private val onImageReceived: (android.graphics.Bitmap?) -> Unit,
    private val onGenreReceived: (String) -> Unit,
    private val onServerUpdate: ((artist: String, track: String, genre: String) -> Unit)? = null,
    private val onPlaybackPositionChanged: ((trackUri: String, positionSeconds: Int, isPaused: Boolean) -> Unit)? = null // For demo mode sync
) {

    private val CLIENT_ID = "YOUR_SPOTIFY_CLIENT_ID"
    private val CLIENT_SECRET = "YOUR_SPOTIFY_CLIENT_SECRET"
    private val REDIRECT_URI = "com.example.mypulse://callback"

    private var spotifyAppRemote: SpotifyAppRemote? = null
    private var webApiToken: String? = null
    private var apiService: SpotifyService
    private var openAIService: OpenAIService
    
    // TODO: Replace with your actual API Key or fetch from a secure source
    private val OPENAI_API_KEY = "YOUR_OPENAI_API_KEY" 

    init {
        val retrofit = Retrofit.Builder()
            .baseUrl("https://api.spotify.com/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
        apiService = retrofit.create(SpotifyService::class.java)

        // OpenAI Retrofit
        val okHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        val openAIRetrofit = Retrofit.Builder()
            .baseUrl("https://api.openai.com/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
        openAIService = openAIRetrofit.create(OpenAIService::class.java)
    }

    fun connect() {
        Log.d("SpotifyManager", "Connecting...")
        fetchAccessToken()
        
        val connectionParams = ConnectionParams.Builder(CLIENT_ID)
            .setRedirectUri(REDIRECT_URI)
            .showAuthView(true)
            .build()

        SpotifyAppRemote.connect(context, connectionParams, object : Connector.ConnectionListener {
            override fun onConnected(appRemote: SpotifyAppRemote) {
                spotifyAppRemote = appRemote
                Log.d("SpotifyManager", "Connected!")
                onStatusChanged("🟢 Connected! Waiting for music...")
                startSongTracking()
                startPeriodicPolling()  // Start polling for demo mode
            }

            override fun onFailure(throwable: Throwable) {
                Log.e("SpotifyManager", "Connection Failed: ${throwable.message}")
                onStatusChanged("Connection Failed: ${throwable.message}")
            }
        })
    }

    fun disconnect() {
        stopPolling()
        spotifyAppRemote?.let { SpotifyAppRemote.disconnect(it) }
    }
    
    // Periodic polling for demo mode position sync
    private var pollingJob: Job? = null
    private val pollingScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    
    private fun startPeriodicPolling() {
        pollingJob?.cancel()
        pollingJob = pollingScope.launch {
            while (isActive) {
                // Poll every second when connected
                spotifyAppRemote?.playerApi?.playerState?.setResultCallback { playerState ->
                    val track = playerState.track
                    if (track != null) {
                        val positionSeconds = (playerState.playbackPosition / 1000).toInt()
                        onPlaybackPositionChanged?.invoke(track.uri, positionSeconds, playerState.isPaused)
                    }
                }
                delay(1000)
            }
        }
    }
    
    private fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    private fun fetchAccessToken() {
        val authString = "$CLIENT_ID:$CLIENT_SECRET"
        val authHeader = "Basic " + Base64.encodeToString(authString.toByteArray(), Base64.NO_WRAP)
        val tokenUrl = "https://accounts.spotify.com/api/token"

        apiService.getAccessToken(tokenUrl, authHeader).enqueue(object : Callback<TokenResponse> {
            override fun onResponse(call: Call<TokenResponse>, response: Response<TokenResponse>) {
                if (response.isSuccessful) {
                    webApiToken = response.body()?.accessToken
                    Log.d("SpotifyManager", "Token OK")
                } else {
                    Log.e("SpotifyManager", "Token Error: ${response.code()}")
                }
            }
            override fun onFailure(call: Call<TokenResponse>, t: Throwable) {
                Log.e("SpotifyManager", "Token Network Error: ${t.message}")
            }
        })
    }

    private fun startSongTracking() {
        spotifyAppRemote?.playerApi?.subscribeToPlayerState()?.setEventCallback { playerState ->
            val track: Track? = playerState.track
            if (track != null) {
                val status = if (playerState.isPaused) "⏸️ Stopped" else "🎧 Playing"
                onStatusChanged(status)
                onSongChanged("${track.name} - ${track.artist.name}")

                val trackId = track.uri.split(":").last()
                val artistId = track.artist.uri.split(":").last() // Get Artist ID
                val isPlaying = !playerState.isPaused
                
                // Emit playback position for demo mode sync
                val positionSeconds = (playerState.playbackPosition / 1000).toInt()
                onPlaybackPositionChanged?.invoke(track.uri, positionSeconds, playerState.isPaused)
                
                // Fetch Genre, analyze mood, and auto-update server if song changed while playing
                fetchArtistGenre(artistId, track.name, track.artist.name, track.uri, isPlaying)
                
                // Fetch Image
                spotifyAppRemote?.imagesApi?.getImage(track.imageUri)?.setResultCallback { bitmap ->
                    onImageReceived(bitmap)
                }
            } else {
                onStatusChanged("Music stopped")
                onMoodDetected("Waiting for music...")
                onImageReceived(null)
                // Notify demo mode that playback stopped
                onPlaybackPositionChanged?.invoke("", 0, true)
            }
        }
    }


    // Track last sent song to avoid duplicate updates
    private var lastSentTrackUri: String? = null
    private var lastKnownIsPlaying: Boolean = false


    private fun fetchArtistGenre(artistId: String, trackName: String, artistName: String, trackUri: String, isPlaying: Boolean) {
        if (webApiToken == null) return

        apiService.getArtist(artistId, "Bearer $webApiToken").enqueue(object : Callback<Artist> {
            override fun onResponse(call: Call<Artist>, response: Response<Artist>) {
                val artist = response.body()
                if (response.isSuccessful && artist != null) {
                    val genres = artist.genres.take(2).joinToString(", ") { it.replaceFirstChar { char -> char.uppercase() } }
                    val genreString = if (genres.isNotEmpty()) genres else "Unknown"
                    onGenreReceived(genreString)
                    
                    // Trigger OpenAI Analysis (for UI display)
                    analyzeMoodWithOpenAI(artistName, trackName, genreString)
                    
                    // Auto-update server when song changes and is playing
                    if (isPlaying && trackUri != lastSentTrackUri) {
                        lastSentTrackUri = trackUri
                        Log.d("SpotifyManager", "Song changed while playing, triggering server update callback...")
                        // Use callback instead of direct call so MainActivity can include heartRate
                        onServerUpdate?.invoke(artistName, trackName, genreString)
                    }
                } else {
                    Log.e("SpotifyManager", "Genre Error: ${response.code()}")
                    // Fallback using just track info
                    analyzeMoodWithOpenAI(artistName, trackName, "Unknown")
                }
            }

            override fun onFailure(call: Call<Artist>, t: Throwable) {
                 Log.e("SpotifyManager", "Genre Network Error: ${t.message}")
                 analyzeMoodWithOpenAI(artistName, trackName, "Unknown")
            }
        })
    }

    private fun analyzeMoodWithOpenAI(artist: String, track: String, genre: String) {
        if (OPENAI_API_KEY == "PLACEHOLDER_KEY") {
            onMoodDetected("⚠️ Key Missing")
            return
        }

        val systemPrompt = """
            You are a deterministic music mood classifier for a production app.
            Internally reason using two latent dimensions:
            - Valence (negative to positive)
            - Arousal (low to high)

            Then output EXACTLY ONE label from the allowed list.
            No explanations, no punctuation, no quotes.

            Allowed labels:
            Happy, Calm, Sad, Angry, Energetic, Romantic, Focus, Anxious, Neutral, Unknown

            Rules:
            1) Use public/common perception for widely known tracks.
            2) If the track is obscure or ambiguous, prefer Neutral or Unknown.
            3) Artist genres are artist-level only; use them as a weak prior.
            4) Emotional keywords in the track title are strong signals.
            5) Listening context (playlist name) has the highest priority if present.
            6) If confidence is below ~60%, output Unknown.
            7) Be consistent across identical inputs.

            Heuristics (soft guidance):
            - High-energy genres → Energetic
            - Ballads / love-themed slow tracks → Romantic or Sad
            - Ambient / lo-fi / classical / instrumental → Calm or Focus
            - Remix/club/edit cues → Energetic
            - Acoustic/unplugged cues → Calm or Romantic
            - If heuristics conflict, prioritize:
              context > title emotion > known-track perception > artist persona > genre.
        """.trimIndent()

        val userPrompt = """
            Artist: $artist
            Track: $track
            Artist genre (normalized): $genre
            Listening context (optional): None

            Return one allowed label only.
        """.trimIndent()

        val messages = listOf(
            Message("system", systemPrompt),
            Message("user", userPrompt)
        )

        val request = ChatCompletionRequest(
            model = "gpt-4.1-mini", // User requested this specific model name
            messages = messages
        )

        onMoodDetected("Analiz ediliyor...")

        openAIService.createChatCompletion("Bearer $OPENAI_API_KEY", request).enqueue(object : Callback<com.example.app2.openai.ChatCompletionResponse> {
            override fun onResponse(call: Call<com.example.app2.openai.ChatCompletionResponse>, response: Response<com.example.app2.openai.ChatCompletionResponse>) {
                if (response.isSuccessful) {
                    val mood = response.body()?.choices?.firstOrNull()?.message?.content?.trim() ?: "Unknown"
                    onMoodDetected(mood)
                } else {
                    Log.e("SpotifyManager", "OpenAI Error: ${response.code()} ${response.errorBody()?.string()}")
                    onMoodDetected("⚠️ AI Error ${response.code()}")
                }
            }

            override fun onFailure(call: Call<com.example.app2.openai.ChatCompletionResponse>, t: Throwable) {
                Log.e("SpotifyManager", "OpenAI Network Error: ${t.message}")
                onMoodDetected("⚠️ Net Error")
            }
        })
    }

}
