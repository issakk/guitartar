package com.guitartar.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun GuitarTarApp(viewModel: GuitarTarViewModel) {
    val screen by viewModel.screen.collectAsStateWithLifecycle()
    val quantize by viewModel.quantize.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val positionSec by viewModel.positionSec.collectAsStateWithLifecycle()
    val playbackDurationSec by viewModel.playbackDurationSec.collectAsStateWithLifecycle()
    val recordingElapsedSec by viewModel.recordingElapsedSec.collectAsStateWithLifecycle()
    val recordingLevel by viewModel.recordingLevel.collectAsStateWithLifecycle()

    val context = LocalContext.current
    var micNotice by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            micNotice = null
            viewModel.analyze(uri, quantize)
        }
    }

    val micPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                micNotice = null
                viewModel.startRecording()
            } else {
                micNotice = "需要麦克风权限才能录音，请在系统设置中允许后重试。"
            }
        }

    when (val state = screen) {
        is AppScreen.Home -> HomeScreen(
            quantize = quantize,
            onQuantizeChange = viewModel::updateQuantize,
            onPickAudio = { picker.launch(arrayOf("audio/*")) },
            onRecord = {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    micNotice = null
                    viewModel.startRecording()
                } else {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            notice = micNotice,
        )

        is AppScreen.Recording -> RecordingScreen(
            elapsedSec = recordingElapsedSec,
            level = recordingLevel,
            onStop = viewModel::stopRecording,
            onCancel = viewModel::cancelRecording,
        )

        is AppScreen.Analyzing -> AnalyzingScreen(
            progress = state.progress,
            stage = state.stage,
            onCancel = viewModel::goHome,
        )

        is AppScreen.Result -> TabScreen(
            document = state.document,
            isPlaying = isPlaying,
            positionSec = positionSec,
            playbackDurationSec = playbackDurationSec,
            onBack = viewModel::goHome,
            onTogglePlay = viewModel::togglePlayback,
        )

        is AppScreen.Error -> ErrorScreen(
            message = state.message,
            canRetry = state.canRetry,
            onRetry = viewModel::retry,
            onBack = viewModel::goHome,
        )
    }
}
