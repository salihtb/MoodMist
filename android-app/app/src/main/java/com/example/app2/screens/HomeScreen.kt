package com.example.app2.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.app2.data.Profile
import com.example.app2.R
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background

// Added a placeholder ID for representing the "Custom" state in the dropdown.
const val CUSTOM_PROFILE_ID_PLACEHOLDER = "custom_profile_id_placeholder"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    deviceOn: Boolean,
    onDeviceOnSwitchChange: (Boolean) -> Unit,
    onUpdateDevice: () -> Unit,
    onSyncDevice: () -> Unit,
    profiles: List<Profile>,
    activeProfileId: String?, // Can now be CUSTOM_PROFILE_ID_PLACEHOLDER
    onProfileSelected: (String) -> Unit,
    isCustomActive: Boolean, // New state to indicate if custom settings are active
    customProfileName: String, // New parameter for the localized "Custom" name
    spotifyStatus: String = "",
    spotifySong: String = "",
    spotifyMood: String = "",
    spotifyBitmap: Bitmap? = null,
    spotifyGenre: String = "",
    heartRate: Double = 0.0 // New parameter
) {
    var profileDropdownExpanded by remember { mutableStateOf(false) }

    val currentProfileDisplayName = if (isCustomActive) {
        customProfileName
    } else {
        profiles.find { it.id == activeProfileId }?.name ?: stringResource(R.string.select_profile)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(stringResource(R.string.active_profile), style = MaterialTheme.typography.titleMedium)
        ExposedDropdownMenuBox(
            expanded = profileDropdownExpanded,
            onExpandedChange = { profileDropdownExpanded = !profileDropdownExpanded }
        ) {
            OutlinedTextField(
                value = currentProfileDisplayName,
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.select_profile)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = profileDropdownExpanded) },
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor()
            )
            ExposedDropdownMenu(
                expanded = profileDropdownExpanded,
                onDismissRequest = { profileDropdownExpanded = false }
            ) {
                // If custom is active, "Custom" is displayed in the TextField but isn't a selectable item.
                // Selecting any actual profile will turn off custom mode.
                profiles.forEach { profile ->
                    DropdownMenuItem(
                        text = { Text(profile.name) },
                        onClick = {
                            onProfileSelected(profile.id) // This will turn off isCustomActive in MainScreen
                            profileDropdownExpanded = false
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
        ) {
            Text(text = stringResource(R.string.device_on_off), modifier = Modifier.weight(1f))
            Switch(
                checked = deviceOn,
                onCheckedChange = onDeviceOnSwitchChange
            )
        }

        Button(
            onClick = onUpdateDevice,
            modifier = Modifier.fillMaxWidth(),
            // Update button on Home Screen should ideally work with the *selected saved profile*.
            // If custom settings are active, this button might be disabled,
            // or it could apply the last *saved* active profile.
            // The current implementation in MainScreen tries to apply the last saved active profile if custom is active.
            enabled = deviceOn && (activeProfileId != null && activeProfileId != CUSTOM_PROFILE_ID_PLACEHOLDER || profiles.isNotEmpty())
        ) {
            Text(text = stringResource(R.string.update_device_settings))
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Button(
                onClick = onSyncDevice,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = stringResource(R.string.sync_device_status))
            }

            // --- SPOTIFY CARD ---
            if (spotifySong.isNotEmpty() || spotifyStatus.isNotEmpty()) {
                val isStopped = spotifyStatus.contains("Stopped", ignoreCase = true) || spotifyStatus.contains("Paused", ignoreCase = true)
                val isError = spotifyStatus.contains("Failed", ignoreCase = true) || spotifyStatus.contains("Error", ignoreCase = true)

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp), // Add horizontal padding to center/contain it better
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(24.dp) // More rounded
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        // Status Header
                        Text(
                            text = if (spotifyStatus.isEmpty()) "Spotify" else spotifyStatus,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isError) Color(0xFFFF5252) else if (isStopped) Color(0xFFECA332) else MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        if (spotifySong.isNotEmpty()) {
                            // Album Art
                            if (spotifyBitmap != null) {
                                Image(
                                    bitmap = spotifyBitmap.asImageBitmap(),
                                    contentDescription = "Album Art",
                                    modifier = Modifier
                                        .size(240.dp)
                                        .background(Color.LightGray, RoundedCornerShape(16.dp)),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(240.dp)
                                        .background(Color.DarkGray, RoundedCornerShape(16.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("No Image", color = Color.White)
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            // Song & Artist
                            Text(
                                text = spotifySong.split("-").firstOrNull()?.trim() ?: spotifySong,
                                style = MaterialTheme.typography.headlineMedium, // Bigger
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = spotifySong.split("-").lastOrNull()?.trim() ?: "",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.Gray,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            // Placeholder when no song is playing
                            Text(
                                text = "No music playing",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.Gray,
                                textAlign = TextAlign.Center
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                    // Mood / Status / Error Message
                    // ALWAYS SHOW THIS if it exists
                    if (spotifyMood.isNotEmpty()) {
                        val isMoodError = spotifyMood.contains("Error")
                        Text(
                            text = spotifyMood,
                            style = MaterialTheme.typography.titleMedium, // Restored style
                            fontWeight = FontWeight.SemiBold,
                            color = if (isMoodError) Color(0xFFFF5252) else Color(0xFF69F0AE),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    }
                }
            }
        }
    }
}