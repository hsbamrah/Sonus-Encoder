package com.sonususac.app

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.ViewModelProvider
import com.sonususac.app.audio.EncodingForegroundService
import com.sonususac.app.ui.AppThemeMode
import com.sonususac.app.ui.ConverterScreen
import com.sonususac.app.ui.ConverterViewModel
import com.sonususac.app.ui.SonusTheme

class MainActivity : ComponentActivity() {

    private lateinit var converterViewModel: ConverterViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )

        converterViewModel = ViewModelProvider(this)[ConverterViewModel::class.java]

        if (savedInstanceState == null) {
            handleIncomingShareIntent(intent)
        }

        setContent {
            val uiState by converterViewModel.uiState.collectAsState()
            val systemDark = isSystemInDarkTheme()
            val isDark = when (uiState.themeMode) {
                AppThemeMode.SYSTEM -> systemDark
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }

            LaunchedEffect(isDark) {
                val barStyle = if (isDark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle
                )
            }

            SonusTheme(
                themeMode = uiState.themeMode,
                dynamicColor = uiState.useDynamicColor,
                paletteSeed = uiState.paletteSeed
            ) {
                ConverterScreen(viewModel = converterViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShareIntent(intent)
    }

    override fun onDestroy() {
        if (isFinishing && ::converterViewModel.isInitialized) {
            converterViewModel.cancelActiveConversion()
            EncodingForegroundService.stop(applicationContext)
        }
        super.onDestroy()
    }

    private fun handleIncomingShareIntent(incoming: Intent?) {
        if (incoming == null) return
        val action = incoming.action ?: return
        val isMediaInfoTarget = incoming.component?.className?.endsWith("MediaInfoShareActivity") == true

        val uris = extractSharedUris(incoming, action)
        if (uris.isEmpty()) return

        if (isMediaInfoTarget) {
            converterViewModel.openExternalMediaInfo(uris.first())
        } else {
            converterViewModel.addAudioUris(uris, fromShare = true)
        }
    }

    private fun extractSharedUris(incoming: Intent, action: String): List<Uri> {
        val collected = LinkedHashSet<Uri>()
        when (action) {
            Intent.ACTION_SEND -> {
                IntentCompat.getParcelableExtra(incoming, Intent.EXTRA_STREAM, Uri::class.java)?.let {
                    collected.add(it)
                }
            }

            Intent.ACTION_SEND_MULTIPLE -> {
                IntentCompat.getParcelableArrayListExtra(incoming, Intent.EXTRA_STREAM, Uri::class.java)?.let {
                    collected.addAll(it)
                }
            }

            Intent.ACTION_VIEW -> {
                incoming.data?.let { collected.add(it) }
            }
        }

        val clipData = incoming.clipData
        if (clipData != null) {
            for (i in 0 until clipData.itemCount) {
                clipData.getItemAt(i)?.uri?.let { collected.add(it) }
            }
        }
        return collected.toList()
    }
}
