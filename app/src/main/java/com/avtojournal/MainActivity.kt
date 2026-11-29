package com.avtojournal

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import com.avtojournal.ui.AppNavHost
import com.avtojournal.ui.LocalAppContainer
import com.avtojournal.ui.theme.AvtoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as AvtoApp).container
        setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                AvtoTheme {
                    AppNavHost()
                }
            }
        }
    }
}
