package com.guitartar.app.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun GuitarTarApp(viewModel: GuitarTarViewModel) {
    val screen by viewModel.screen.collectAsStateWithLifecycle()
    val quantize by viewModel.quantize.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val positionSec by viewModel.positionSec.collectAsStateWithLifecycle()
    val playbackDurationSec by viewModel.playbackDurationSec.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            viewModel.analyze(uri, quantize)
        }
    }

    when (val state = screen) {
        is AppScreen.Home -> HomeScreen(
            quantize = quantize,
            onQuantizeChange = viewModel::updateQuantize,
            onPickAudio = { picker.launch(arrayOf("audio/*")) },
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
            onRetry = viewModel::retry,
            onBack = viewModel::goHome,
        )
    }
}
