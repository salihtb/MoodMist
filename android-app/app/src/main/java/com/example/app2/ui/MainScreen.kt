package com.example.app2.ui

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.app2.R
import com.example.app2.data.Alarm
import com.example.app2.data.EmotionSetting
import com.example.app2.data.Profile
import com.example.app2.network.NetworkManager
import com.example.app2.screens.AlarmScreen
import com.example.app2.screens.EditProfileScreen
import com.example.app2.data.HeartRateManager
import androidx.compose.runtime.collectAsState
import com.example.app2.screens.HomeScreen
import com.example.app2.screens.ImageControlScreen
import com.example.app2.screens.ManualControlScreen
import com.example.app2.screens.ProfileManagementScreen
import com.example.app2.screens.Screen
import com.example.app2.screens.SettingsScreen
import com.example.app2.screens.DemoSongsScreen
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.UUID


// Helper functions for SharedPreferences and Profile Management
private val gson = Gson()
private const val PROFILES_KEY = "user_profiles"
private const val ACTIVE_PROFILE_ID_KEY = "active_profile_id"
private const val ALARMS_KEY = "user_alarms"

// --- इं Ensure this function is exactly as below ---
fun defaultDeviceEmotionSettings(): List<EmotionSetting> {
    return listOf(
        EmotionSetting("Neutral", 1f, 1f, false),
        EmotionSetting("Happy", 10f, 5f, true),
        EmotionSetting("Angry", 5f, 2f, false), // VERIFY: Changed "Surprise" to "Angry"
        EmotionSetting("Sad", 20f, 10f, false)
    )
}
// --- End of critical section ---

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    darkTheme: Boolean,
    onDarkThemeChange: (Boolean) -> Unit,
    currentLanguage: String,
    onLanguageChange: (String) -> Unit,
    spotifyStatus: String = "",
    spotifySong: String = "",
    spotifyMood: String = "",
    spotifyBitmap: Bitmap? = null,
    spotifyGenre: String = ""
) {
    val context = LocalContext.current

    // YENİ EKLENEN KISIM: Bildirim izni isteme mantığı
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (!isGranted) {
            // İsteğe bağlı: Kullanıcı izni reddederse bir bilgilendirme gösterebilirsiniz.
            Toast.makeText(context, "Notifications permission denied.", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(key1 = true) {
        // Sadece Android 13 (TIRAMISU) ve üzeri için izin iste
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
    // YENİ EKLENEN KISIM BİTİŞİ

    // --- HEART RATE INTEGRATION ---
    val heartRateManager = remember { HeartRateManager(context) }
    val heartRate by heartRateManager.heartRate.collectAsState()

    DisposableEffect(Unit) {
        heartRateManager.startListening()
        onDispose {
            heartRateManager.stopListening()
        }
    }
    // -----------------------------


    val sharedPreferences = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }

    fun saveProfilesToPrefs(profiles: List<Profile>) {
        val json = gson.toJson(profiles)
        sharedPreferences.edit().putString(PROFILES_KEY, json).apply()
    }

    fun loadProfilesFromPrefs(): MutableList<Profile> {
        val json = sharedPreferences.getString(PROFILES_KEY, null)
        return if (json != null) {
            try {
                val type = object : TypeToken<MutableList<Profile>>() {}.type
                gson.fromJson(json, type) ?: mutableListOf()
            } catch (e: Exception) {
                mutableListOf()
            }
        } else {
            mutableListOf()
        }
    }

    fun saveAlarmsToPrefs(alarms: List<Alarm>) {
        val json = gson.toJson(alarms)
        sharedPreferences.edit().putString(ALARMS_KEY, json).apply()
    }

    fun loadAlarmsFromPrefs(): List<Alarm> {
        val json = sharedPreferences.getString(ALARMS_KEY, null)
        return if (json != null) {
            try {
                val type = object : TypeToken<List<Alarm>>() {}.type
                gson.fromJson(json, type) ?: emptyList()
            } catch (e: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }
    }


    var userProfiles by remember { mutableStateOf(loadProfilesFromPrefs()) }
    var activeProfileId by remember {
        mutableStateOf(sharedPreferences.getString(ACTIVE_PROFILE_ID_KEY, null))
    }
    var isCustomSettingsActive by remember { mutableStateOf(false) }

    val defaultProfileNameText = stringResource(id = R.string.default_profile_name)
    val customProfileNameText = stringResource(id = R.string.custom_profile_name)

    var alarms by remember { mutableStateOf<List<Alarm>>(loadAlarmsFromPrefs()) }


    LaunchedEffect(Unit) {
        if (userProfiles.isEmpty()) {
            val defaultProfile = Profile(name = defaultProfileNameText, emotionSettings = defaultDeviceEmotionSettings()) // Uses the function above
            userProfiles = mutableListOf(defaultProfile)
            saveProfilesToPrefs(userProfiles)
            if (activeProfileId == null) {
                activeProfileId = defaultProfile.id
                sharedPreferences.edit().putString(ACTIVE_PROFILE_ID_KEY, activeProfileId).apply()
                isCustomSettingsActive = false
            }
        } else if (activeProfileId == null && userProfiles.isNotEmpty()) {
            activeProfileId = userProfiles.first().id
            sharedPreferences.edit().putString(ACTIVE_PROFILE_ID_KEY, activeProfileId).apply()
            isCustomSettingsActive = false
        }
    }

    fun getActiveProfile(): Profile? {
        if (isCustomSettingsActive) return null
        return userProfiles.find { it.id == activeProfileId }
    }

    var currentDeviceEmotionSettings by remember {
        mutableStateOf(getActiveProfile()?.emotionSettings ?: defaultDeviceEmotionSettings()) // Initialized with defaults if no profile
    }
    var deviceOn by remember { mutableStateOf(true) }

    var photoBitmapForImageScreen by remember { mutableStateOf<Bitmap?>(null) }


    LaunchedEffect(activeProfileId, userProfiles, isCustomSettingsActive) {
        if (!isCustomSettingsActive) {
            val newActiveProfile = getActiveProfile()
            currentDeviceEmotionSettings = newActiveProfile?.emotionSettings ?: defaultDeviceEmotionSettings() // Uses defaults if profile becomes null
        }
    }

    var selectedTab by remember { mutableStateOf<Screen>(Screen.Home) }
    var navExpanded by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showEditProfileScreenFor by remember { mutableStateOf<Profile?>(null) }
    var isEditingNewProfile by remember { mutableStateOf(false) }

    val syncedSuccessfullyMessage = stringResource(R.string.synced_successfully)
    val syncFailedDefaultMessage = stringResource(R.string.sync_failed_default)
    val deviceSettingsUpdatedMessage = stringResource(R.string.device_settings_updated)
    val deviceUpdateFailedMessage = stringResource(R.string.device_update_failed)
    val errorUploadingImageMessage = stringResource(R.string.error_uploading_image)
    val photoSentSuccessfullyMessage = stringResource(R.string.photo_sent_successfully)
    val sendFailedMessage = stringResource(R.string.send_failed)
    val noPhotoToSendMesssage = stringResource(R.string.no_photo_to_send)
    val deviceOffActionDisabledMessage = stringResource(R.string.device_off_action_disabled)
    val profileSavedMessage = stringResource(R.string.profile_saved_successfully)
    val profileDeletedMessage = stringResource(R.string.profile_deleted_successfully)
    val manualSettingsAppliedMessage = stringResource(R.string.manual_settings_applied)
    val noProfilesToUpdateDeviceMessage = stringResource(R.string.no_profiles_to_update_device)
    val syncedSettingsAppliedAsCustomMessage = stringResource(R.string.synced_settings_applied_as_custom)
    val syncedSettingsMatchedProfileMessage = stringResource(R.string.synced_settings_matched_profile)
    val errorSelectingImageMessage = stringResource(R.string.error_selecting_image)


    fun syncDevice() {
        scope.launch(Dispatchers.IO) {
            NetworkManager.getDeviceStatus { success, response, syncedStatus ->
                scope.launch {
                    if (success && syncedStatus != null) {
                        deviceOn = syncedStatus.deviceOn

                        val syncedEmotions = syncedStatus.emotions
                        val matchingProfile = userProfiles.find { profile ->
                            profile.emotionSettings.toSet() == syncedEmotions.toSet()
                        }

                        if (matchingProfile != null) {
                            activeProfileId = matchingProfile.id
                            sharedPreferences.edit().putString(ACTIVE_PROFILE_ID_KEY, activeProfileId).apply()
                            isCustomSettingsActive = false
                            snackbarHostState.showSnackbar(syncedSettingsMatchedProfileMessage.format(matchingProfile.name))
                        } else {
                            currentDeviceEmotionSettings = syncedEmotions
                            isCustomSettingsActive = true
                            snackbarHostState.showSnackbar(syncedSettingsAppliedAsCustomMessage)
                        }
                    } else {
                        snackbarHostState.showSnackbar(response ?: syncFailedDefaultMessage)
                    }
                }
            }
        }
    }

    fun updateDeviceSettingsWithProfile() {
        val profileToUse = getActiveProfile()
        if (profileToUse == null) {
            if(isCustomSettingsActive) {
                val lastSavedActiveProfileId = sharedPreferences.getString(ACTIVE_PROFILE_ID_KEY, null)
                val lastSavedProfile = userProfiles.find { it.id == lastSavedActiveProfileId }
                if (lastSavedProfile != null) {
                    scope.launch(Dispatchers.IO) {
                        NetworkManager.updateDeviceRequest(
                            deviceOn,
                            lastSavedProfile.emotionSettings
                        ) { successNwk, responseNwk ->
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    responseNwk ?: if (successNwk) deviceSettingsUpdatedMessage else deviceUpdateFailedMessage
                                )
                                // EĞER BAŞARILIYSA, SENKRONİZE ET (YENİ EKLENEN KISIM)
                                if(successNwk) {
                                    syncDevice()
                                }
                            }
                        }
                    }
                } else {
                    scope.launch { snackbarHostState.showSnackbar(noProfilesToUpdateDeviceMessage) }
                }
                return
            } else {
                scope.launch { snackbarHostState.showSnackbar(noProfilesToUpdateDeviceMessage) }
                return
            }
        }
        scope.launch(Dispatchers.IO) {
            NetworkManager.updateDeviceRequest(
                deviceOn,
                profileToUse.emotionSettings
            ) { successNwk, responseNwk ->
                scope.launch {
                    snackbarHostState.showSnackbar(
                        responseNwk ?: if (successNwk) deviceSettingsUpdatedMessage else deviceUpdateFailedMessage
                    )
                    // EĞER BAŞARILIYSA, SENKRONİZE ET (YENİ EKLENEN KISIM)
                    if(successNwk) {
                        syncDevice()
                    }
                }
            }
        }
    }

    fun applyManualSettingsToDevice() {
        scope.launch(Dispatchers.IO) {
            NetworkManager.updateDeviceRequest(
                deviceOn,
                currentDeviceEmotionSettings
            ) { successNwk, responseNwk ->
                scope.launch {
                    snackbarHostState.showSnackbar(
                        responseNwk ?: if (successNwk) manualSettingsAppliedMessage else deviceUpdateFailedMessage
                    )
                    // EĞER BAŞARILIYSA, SENKRONİZE ET (YENİ EKLENEN KISIM)
                    if(successNwk) {
                        syncDevice()
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        syncDevice()
    }

    val photoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        photoBitmapForImageScreen = bitmap
    }

    val uploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            try {
                val bitmap = if (Build.VERSION.SDK_INT < 28) {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(context.contentResolver, it)
                } else {
                    val source = ImageDecoder.createSource(context.contentResolver, it)
                    ImageDecoder.decodeBitmap(source)
                }
                photoBitmapForImageScreen = bitmap
            } catch (e: Exception) {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        errorSelectingImageMessage.format(e.localizedMessage ?: "Unknown error")
                    )
                }
            }
        }
    }

    fun sendPhotoFromImageScreen() {
        photoBitmapForImageScreen?.let { bitmap ->
            scope.launch(Dispatchers.IO) {
                // Only include Spotify data if music is currently playing
                val isMusicPlaying = spotifyStatus.contains("Playing", ignoreCase = true)
                
                var songTrack: String? = null
                var songArtist: String? = null
                var songGenreToSend: String? = null
                
                // Parse song info only if music is playing
                if (isMusicPlaying && spotifySong.isNotBlank() && spotifySong.contains(" - ")) {
                    val parts = spotifySong.split(" - ", limit = 2)
                    if (parts.size == 2) {
                        songTrack = parts[0].trim()
                        songArtist = parts[1].trim()
                        songGenreToSend = spotifyGenre.takeIf { it.isNotBlank() }
                    }
                }
                
                // Send photo with song info (only if playing) for server-side OpenAI mood detection
                NetworkManager.sendPhotoRequest(
                    bitmap = bitmap,
                    songArtist = songArtist,
                    songTrack = songTrack,
                    songGenre = songGenreToSend,
                    heartRate = heartRate.toInt().takeIf { it > 0 }
                ) { successNwk, responseNwk ->
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            responseNwk ?: if (successNwk) photoSentSuccessfullyMessage else sendFailedMessage
                        )
                        if (successNwk) {
                            photoBitmapForImageScreen = null
                        }
                    }
                }
            }
        } ?: run {
            scope.launch {
                snackbarHostState.showSnackbar(noPhotoToSendMesssage)
            }
        }
    }

    val screenHomeTitle = stringResource(R.string.home)
    val screenManualTitle = stringResource(R.string.manual_control)
    val screenImageTitle = stringResource(R.string.image_control)
    val screenSettingsTitle = stringResource(R.string.settings)
    val screenProfileManagementTitle = stringResource(R.string.profile_management)
    val screenAlarmTitle = stringResource(R.string.alarm)


    val collapseNavDesc = stringResource(R.string.collapse_navigation)
    val expandNavDesc = stringResource(R.string.expand_navigation)

    if (isEditingNewProfile || showEditProfileScreenFor != null) {
        val profileBeingEdited = if (isEditingNewProfile) null else showEditProfileScreenFor
        val initialSettingsForEdit = if (isEditingNewProfile && isCustomSettingsActive) {
            currentDeviceEmotionSettings
        } else {
            profileBeingEdited?.emotionSettings ?: defaultDeviceEmotionSettings() // Uses MainScreen's default
        }

        EditProfileScreen(
            initialProfile = if (isEditingNewProfile) {
                Profile(id = UUID.randomUUID().toString(), name = "", emotionSettings = initialSettingsForEdit)
            } else {
                showEditProfileScreenFor?.copy(emotionSettings = initialSettingsForEdit)
            },
            onSaveProfile = { profileToSave ->
                val updatedProfiles = userProfiles.toMutableList()
                val existingIndex = updatedProfiles.indexOfFirst { it.id == profileToSave.id }

                if (existingIndex != -1) {
                    updatedProfiles[existingIndex] = profileToSave
                } else {
                    updatedProfiles.add(profileToSave)
                }
                userProfiles = updatedProfiles
                saveProfilesToPrefs(userProfiles)

                activeProfileId = profileToSave.id
                sharedPreferences.edit().putString(ACTIVE_PROFILE_ID_KEY, activeProfileId).apply()
                isCustomSettingsActive = false
                scope.launch { snackbarHostState.showSnackbar(profileSavedMessage) }
                showEditProfileScreenFor = null
                isEditingNewProfile = false
            },
            onCancel = {
                showEditProfileScreenFor = null
                isEditingNewProfile = false
            }
        )
    } else {
        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            modifier = Modifier.fillMaxSize()
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(top = if (!navExpanded) 72.dp else 0.dp)
            ) {

                if (heartRate > 0) {
                    Box(modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp), contentAlignment = Alignment.TopEnd) {
                        Text(
                            text = "❤️ ${heartRate.toInt()} BPM",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }


                when (selectedTab) {
                    Screen.Home ->
                        HomeScreen(
                            deviceOn = deviceOn,
                            onDeviceOnSwitchChange = { changedDeviceOn ->
                                deviceOn = changedDeviceOn
                                if (isCustomSettingsActive) {
                                    applyManualSettingsToDevice()
                                } else if (activeProfileId != null) {
                                    updateDeviceSettingsWithProfile()
                                }
                            },
                            onUpdateDevice = {
                                updateDeviceSettingsWithProfile()
                            },
                            onSyncDevice = { syncDevice() },
                            profiles = userProfiles,
                            activeProfileId = activeProfileId,
                            onProfileSelected = { profileId ->
                                activeProfileId = profileId
                                sharedPreferences.edit().putString(ACTIVE_PROFILE_ID_KEY, profileId).apply()
                                isCustomSettingsActive = false
                                updateDeviceSettingsWithProfile()
                            },
                            isCustomActive = isCustomSettingsActive,
                            customProfileName = customProfileNameText,
                            spotifyStatus = spotifyStatus,
                            spotifySong = spotifySong,
                            spotifyMood = spotifyMood,
                            spotifyBitmap = spotifyBitmap,
                            spotifyGenre = spotifyGenre,
                        )
                    Screen.Manual ->
                        ManualControlScreen(
                            deviceOn = deviceOn,
                            emotionSettings = currentDeviceEmotionSettings,
                            onEmotionSettingChange = { updatedSettings ->
                                currentDeviceEmotionSettings = updatedSettings
                                isCustomSettingsActive = true
                            },
                            showDisabledMessage = {
                                scope.launch { snackbarHostState.showSnackbar(deviceOffActionDisabledMessage) }
                            },
                            onApplyToDevice = {
                                applyManualSettingsToDevice()
                            }
                        )
                    Screen.ProfileManagement -> ProfileManagementScreen(
                        profiles = userProfiles,
                        onAddProfile = { isEditingNewProfile = true; showEditProfileScreenFor = null },
                        onUpdateProfile = { profileToEdit -> showEditProfileScreenFor = profileToEdit; isEditingNewProfile = false },
                        onDeleteProfile = { profileToDelete ->
                            val wasDeletedProfileActive = activeProfileId == profileToDelete.id
                            userProfiles = userProfiles.filterNot { it.id == profileToDelete.id }.toMutableList()
                            saveProfilesToPrefs(userProfiles)

                            if (wasDeletedProfileActive || isCustomSettingsActive) {
                                activeProfileId = userProfiles.firstOrNull()?.id
                                sharedPreferences.edit().putString(ACTIVE_PROFILE_ID_KEY, activeProfileId).apply()
                                isCustomSettingsActive = false
                                if (activeProfileId != null) {
                                    updateDeviceSettingsWithProfile()
                                } else {
                                    currentDeviceEmotionSettings = defaultDeviceEmotionSettings()
                                }
                            }
                            scope.launch { snackbarHostState.showSnackbar(profileDeletedMessage) }
                        },
                        onNavigateToEditProfile = { profile ->
                            if (profile == null) {
                                isEditingNewProfile = true
                                showEditProfileScreenFor = null
                            } else {
                                isEditingNewProfile = false
                                showEditProfileScreenFor = profile
                            }
                        }
                    )
                    Screen.Image ->
                        ImageControlScreen(
                            photoBitmap = photoBitmapForImageScreen,
                            onTakePhoto = { photoLauncher.launch() },
                            onUploadPhoto = { uploadLauncher.launch("image/*") },
                            onSendPhoto = { sendPhotoFromImageScreen() }
                        )
                    Screen.Settings ->
                        SettingsScreen(
                            darkTheme = darkTheme,
                            onDarkThemeChange = onDarkThemeChange,
                            currentLanguage = currentLanguage,
                            onLanguageChange = onLanguageChange
                        )
                    Screen.Alarm ->
                        AlarmScreen(
                            alarms = alarms,
                            profiles = userProfiles, // Pass the list of profiles
                            onAddAlarm = { newAlarm ->
                                alarms = alarms + newAlarm
                                saveAlarmsToPrefs(alarms)
                            },
                            onUpdateAlarm = { alarmToUpdate ->
                                alarms = alarms.map {
                                    if (it.id == alarmToUpdate.id) alarmToUpdate else it
                                }
                                saveAlarmsToPrefs(alarms)
                            },
                            onDeleteAlarm = { alarmToDelete ->
                                alarms = alarms.filterNot { it.id == alarmToDelete.id }
                                saveAlarmsToPrefs(alarms)
                            }
                        )
                    Screen.DemoSongs ->
                        DemoSongsScreen(
                            onDemoSongSelected = { song ->
                                // Start demo mode with foreground service
                                scope.launch {
                                    snackbarHostState.showSnackbar("Demo başlatılıyor: ${song.title}")
                                }
                                
                                // Start the foreground service for background operation
                                val serviceIntent = android.content.Intent(context, com.example.app2.service.DemoModeService::class.java).apply {
                                    action = com.example.app2.service.DemoModeService.ACTION_START
                                    putExtra(com.example.app2.service.DemoModeService.EXTRA_SONG_ID, song.id)
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    context.startForegroundService(serviceIntent)
                                } else {
                                    context.startService(serviceIntent)
                                }
                                
                                android.util.Log.d("Demo", "Started DemoModeService for: ${song.title}")
                            }
                        )
                }
            }

            if (navExpanded) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.4f))
                        .pointerInput(Unit) { detectTapGestures(onTap = { navExpanded = false }) }
                )
                NavigationRail(
                    modifier = Modifier
                        .width(220.dp)
                        .background(MaterialTheme.colorScheme.surface)
                        .windowInsetsPadding(WindowInsets.statusBars),
                    header = {
                        IconButton(
                            onClick = { navExpanded = false },
                            modifier = Modifier.size(48.dp).padding(top = 8.dp, start = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Menu,
                                contentDescription = collapseNavDesc,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                ) {
                    val screens = listOf(
                        Screen.Home.apply { title = screenHomeTitle },
                        Screen.ProfileManagement.apply { title = screenProfileManagementTitle },
                        Screen.Manual.apply { title = screenManualTitle },
                        Screen.Image.apply { title = screenImageTitle },
                        Screen.Alarm.apply { title = screenAlarmTitle },
                        Screen.DemoSongs.apply { title = "Demo Songs" },
                        Screen.Settings.apply { title = screenSettingsTitle }
                    )

                    screens.forEach { screen ->
                        NavigationRailItem(
                            selected = selectedTab.route == screen.route,
                            onClick = {
                                if (selectedTab.route == Screen.Image.route && screen.route != Screen.Image.route) {
                                    photoBitmapForImageScreen = null
                                }
                                selectedTab = screen
                                navExpanded = false
                            },
                            icon = {
                                val iconPainter = when (screen.route) {
                                    Screen.Home.route -> painterResource(id = R.drawable.home)
                                    Screen.Manual.route -> painterResource(id = R.drawable.manual_control_icon)
                                    Screen.Image.route -> painterResource(id = R.drawable.image_upload)
                                    Screen.Settings.route -> painterResource(id = R.drawable.settings_icon)
                                    Screen.Alarm.route -> painterResource(id = R.drawable.alarm)
                                    Screen.ProfileManagement.route -> painterResource(id = R.drawable.profile_management)
                                    Screen.DemoSongs.route -> painterResource(id = R.drawable.manual_control_icon)  // TODO: Add music icon
                                    else -> painterResource(id = R.drawable.home)
                                }
                                Icon(
                                    painter = iconPainter,
                                    contentDescription = screen.title,
                                    modifier = Modifier.size(30.dp),
                                    tint = Color.Unspecified
                                )
                            },
                            label = { Text(text = screen.title, style = MaterialTheme.typography.labelMedium) },
                            alwaysShowLabel = true
                        )
                    }
                }
            } else {
                IconButton(
                    onClick = { navExpanded = true },
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(top = 16.dp, start = 16.dp)
                        .size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Menu,
                        contentDescription = expandNavDesc,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}