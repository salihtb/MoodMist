package com.example.app2.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Timeline segment: start second to end second with emotion
data class MoodSegment(
    val startSec: Int,
    val endSec: Int,  // Use Int.MAX_VALUE for "end"
    val emotion: String
)

data class DemoSong(
    val id: String,
    val title: String,
    val artist: String,
    val trackId: String,
    val gradientColors: List<Color>,
    val timeline: List<MoodSegment>
) {
    fun getMoodAtSecond(second: Int): String {
        return timeline.find { second >= it.startSec && second <= it.endSec }?.emotion ?: "neutral"
    }
}

val demoSongs = listOf(
    DemoSong(
        id = "aynali_kemer",
        title = "Aynalı Kemer",
        artist = "Barış Manço",
        trackId = "5kbX6QlSDGgprK3jVuxGt7",
        gradientColors = listOf(Color(0xFFFFD54F), Color(0xFFFF9800)),
        timeline = listOf(
            MoodSegment(0, 32, "sad"),
            MoodSegment(33, 55, "happy"),
            MoodSegment(56, 86, "sad"),
            MoodSegment(87, 109, "happy"),
            MoodSegment(110, 140, "sad"),
            MoodSegment(141, Int.MAX_VALUE, "happy")
        )
    ),
    DemoSong(
        id = "time",
        title = "Time",
        artist = "Hans Zimmer",
        trackId = "6ZFbXIJkuI1dVNWvzJzown",
        gradientColors = listOf(Color(0xFF64B5F6), Color(0xFF1565C0)),
        timeline = listOf(
            MoodSegment(0, 60, "sad"),
            MoodSegment(61, 150, "neutral"),
            MoodSegment(151, 215, "happy"),
            MoodSegment(216, Int.MAX_VALUE, "sad")
        )
    ),
    DemoSong(
        id = "dunyanin_sonuna",
        title = "Dünyanın Sonuna Doğmuşum",
        artist = "maNga",
        trackId = "2AlPvpsWlG7dEfhfNf9qJR",
        gradientColors = listOf(Color(0xFFE57373), Color(0xFFC62828)),
        timeline = listOf(
            MoodSegment(0, 30, "neutral"),
            MoodSegment(31, 60, "happy"),
            MoodSegment(61, 105, "angry"),
            MoodSegment(106, 140, "happy"),
            MoodSegment(141, 185, "angry"),
            MoodSegment(186, 225, "sad"),
            MoodSegment(226, Int.MAX_VALUE, "angry")
        )
    ),
    DemoSong(
        id = "dagilmak_istiyorum",
        title = "Dağılmak İstiyorum",
        artist = "Model",
        trackId = "7KyNmvyEW7Cv4EHJwXQfS7",
        gradientColors = listOf(Color(0xFF81C784), Color(0xFF2E7D32)),
        timeline = listOf(
            MoodSegment(0, 15, "happy"),
            MoodSegment(16, 45, "sad"),
            MoodSegment(46, 90, "happy"),
            MoodSegment(91, 120, "neutral"),
            MoodSegment(121, Int.MAX_VALUE, "happy")
        )
    )
)

@Composable
fun DemoSongsScreen(
    onDemoSongSelected: (DemoSong) -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Demo Songs",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        Text(
            text = "Bir şarkı seçin - demo modunda yalnızca şarkının mood timeline'ı kullanılacak",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 16.dp)
        )

        demoSongs.forEach { song ->
            DemoSongCard(
                song = song,
                onClick = {
                    // Open Spotify
                    openSpotifyTrack(context, song.trackId)
                    // Notify parent about demo mode activation
                    onDemoSongSelected(song)
                }
            )
        }
    }
}

@Composable
fun DemoSongCard(
    song: DemoSong,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(100.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() },
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    brush = Brush.horizontalGradient(song.gradientColors)
                )
                .padding(16.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Column {
                Text(
                    text = song.title,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = song.artist,
                    fontSize = 14.sp,
                    color = Color.White.copy(alpha = 0.8f)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${song.timeline.size} mood geçişi",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.7f),
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

fun openSpotifyTrack(context: Context, trackId: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:track:$trackId"))
        intent.`package` = "com.spotify.music"
        context.startActivity(intent)
    } catch (e: Exception) {
        // Fallback to web if Spotify app not installed
        val webIntent = Intent(Intent.ACTION_VIEW, 
            Uri.parse("https://open.spotify.com/track/$trackId"))
        context.startActivity(webIntent)
    }
}
