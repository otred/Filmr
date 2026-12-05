package com.filmr.tv.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.filmr.tv.core.player.ExternalPlaybackTracker
import com.filmr.tv.core.torrent.TorrentService
import com.filmr.tv.ui.screens.addons.AddonsScreen
import com.filmr.tv.ui.screens.detail.DetailScreen
import com.filmr.tv.ui.screens.home.HomeScreen
import com.filmr.tv.ui.screens.player.PlayerScreen
import com.filmr.tv.ui.screens.plugin.PluginScreen
import com.filmr.tv.ui.screens.torrent.DirectTorrentScreen
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.net.URLDecoder

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppNavigationEntryPoint {
    fun torrentService(): TorrentService
    fun externalPlaybackTracker(): ExternalPlaybackTracker
}

@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    val context = LocalContext.current
    val entryPoint = remember {
        EntryPointAccessors.fromApplication(context.applicationContext, AppNavigationEntryPoint::class.java)
    }

    NavHost(navController = navController, startDestination = "home") {
        composable("home") {
            HomeScreen(
                onOpenDetail = { type, id ->
                    navController.navigate("detail/$type/$id")
                },
                onOpenAddons = { navController.navigate("addons") },
                onOpenPlugins = { navController.navigate("plugins") },
                onOpenTorrentDirect = { navController.navigate("torrent") }
            )
        }

        composable(
            route = "detail/{type}/{id}",
            arguments = listOf(
                navArgument("type") { type = NavType.StringType },
                navArgument("id") { type = NavType.StringType }
            )
        ) {
            DetailScreen(
                externalPlaybackTracker = entryPoint.externalPlaybackTracker(),
                onBack = { navController.popBackStack() },
                onPlayInInternalPlayer = { encodedUrl, encodedTitle, isTorrent ->
                    navController.navigate("player?url=$encodedUrl&title=$encodedTitle&torrent=$isTorrent")
                }
            )
        }

        composable("addons") {
            AddonsScreen(onBack = { navController.popBackStack() })
        }

        composable("plugins") {
            PluginScreen(onBack = { navController.popBackStack() })
        }

        composable("torrent") {
            DirectTorrentScreen(
                torrentService = entryPoint.torrentService(),
                onBack = { navController.popBackStack() },
                onPlayStream = { encodedUrl, encodedTitle ->
                    navController.navigate("player?url=$encodedUrl&title=$encodedTitle&torrent=true")
                }
            )
        }

        composable(
            route = "player?url={url}&title={title}&torrent={torrent}",
            arguments = listOf(
                navArgument("url") { type = NavType.StringType; defaultValue = "" },
                navArgument("title") { type = NavType.StringType; defaultValue = "Filmr TV" },
                navArgument("torrent") { type = NavType.BoolType; defaultValue = false }
            )
        ) { backStackEntry ->
            val rawUrl = backStackEntry.arguments?.getString("url").orEmpty()
            val rawTitle = backStackEntry.arguments?.getString("title").orEmpty()
            val isTorrent = backStackEntry.arguments?.getBoolean("torrent") ?: false
            PlayerScreen(
                streamUrl = URLDecoder.decode(rawUrl, "UTF-8"),
                title = URLDecoder.decode(rawTitle, "UTF-8"),
                isTorrent = isTorrent,
                torrentService = entryPoint.torrentService(),
                onBack = { navController.popBackStack() }
            )
        }
    }
}
