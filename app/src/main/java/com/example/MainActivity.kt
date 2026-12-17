package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ThemeMode
import com.example.ui.MusicPlayerViewModel
import com.example.ui.SkyBeatHomeScreen
import com.example.ui.theme.SkyBeatTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MusicPlayerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val isDarkMode = when (state.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }

            val context = LocalContext.current
            val lifecycleOwner = LocalLifecycleOwner.current

            val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.READ_MEDIA_AUDIO
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }

            val permissionsToRequest = buildList {
                add(audioPermission)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }.toTypedArray()

            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { results ->
                val audioGranted = results[audioPermission] == true ||
                    ContextCompat.checkSelfPermission(context, audioPermission) ==
                    PackageManager.PERMISSION_GRANTED
                viewModel.onPermissionStatusChanged(audioGranted)
            }

            LaunchedEffect(Unit) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    audioPermission
                ) == PackageManager.PERMISSION_GRANTED
                viewModel.onPermissionStatusChanged(granted)
                if (!granted) {
                    permissionLauncher.launch(permissionsToRequest)
                }
            }

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            audioPermission
                        ) == PackageManager.PERMISSION_GRANTED
                        viewModel.onPermissionStatusChanged(granted)
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            SkyBeatTheme(darkTheme = isDarkMode) {
                SkyBeatHomeScreen(
                    state = state,
                    isDarkMode = isDarkMode,
                    onRequestPermission = {
                        permissionLauncher.launch(permissionsToRequest)
                    },
                    onOpenAppSettings = {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", packageName, null)
                        )
                        startActivity(intent)
                    },
                    onRefreshLibrary = viewModel::refreshLibrary,
                    onSearchQueryChanged = viewModel::onSearchQueryChanged,
                    onSelectSortField = viewModel::onSelectSortField,
                    onToggleDarkMode = { viewModel.toggleDarkMode(isDarkMode) },
                    onTrackClick = viewModel::playTrack,
                    onPlayPause = viewModel::togglePlayPause,
                    onSeekTo = viewModel::seekTo,
                    onNext = viewModel::skipToNext,
                    onPrevious = viewModel::skipToPrevious,
                    onToggleShuffle = viewModel::toggleShuffle,
                    onCycleRepeat = viewModel::cycleRepeatMode,
                    onStartSleepTimerMinutes = viewModel::startSleepTimerMinutes,
                    onStartSleepTimerEndOfTrack = viewModel::startSleepTimerEndOfTrack,
                    onCancelSleepTimer = viewModel::cancelSleepTimer,
                )
            }
        }
    }

    override fun onStop() {
        viewModel.persistCurrentPositionNow()
        super.onStop()
    }
}
