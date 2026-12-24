package com.guitartar.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.guitartar.app.ui.GuitarTarApp
import com.guitartar.app.ui.GuitarTarViewModel
import com.guitartar.app.ui.theme.GuitarTarTheme

class MainActivity : ComponentActivity() {
    private val viewModel: GuitarTarViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GuitarTarTheme {
                GuitarTarApp(viewModel)
            }
        }
    }
}
