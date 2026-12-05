package com.filmr.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.filmr.tv.core.player.ExternalPlaybackTracker
import com.filmr.tv.core.player.ExternalPlayerResultContract
import com.filmr.tv.ui.navigation.AppNavigation
import com.filmr.tv.ui.theme.FilmrTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var externalPlaybackTracker: ExternalPlaybackTracker

    private val externalPlayerLauncher = registerForActivityResult(
        ExternalPlayerResultContract()
    ) { result ->
        externalPlaybackTracker.onActivityResult(result)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        externalPlaybackTracker.activityLauncher = externalPlayerLauncher

        setContent {
            FilmrTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = FilmrTheme.colors.Background
                ) {
                    AppNavigation()
                }
            }
        }
    }

    override fun onDestroy() {
        externalPlaybackTracker.activityLauncher = null
        super.onDestroy()
    }
}
