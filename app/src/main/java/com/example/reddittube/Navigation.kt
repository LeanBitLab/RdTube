package com.lean.reddittube

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.lean.reddittube.RdTubeApp
import com.lean.reddittube.ui.main.HomeScreen
import com.lean.reddittube.ui.main.MainScreenViewModel
import com.lean.reddittube.ui.main.PlayerScreen
import com.lean.reddittube.ui.tv.TvHomeScreen
import com.lean.reddittube.ui.tv.isTvMode
import kotlinx.serialization.Serializable

@Serializable
private data object Home : NavKey

@Serializable
private data object Player : NavKey

@Composable
fun MainNavigation() {
    val backStack = rememberNavBackStack(Home)
    val app = LocalContext.current.applicationContext as RdTubeApp
    val isTv = remember { isTvMode(app) }
    val viewModel: MainScreenViewModel = viewModel { MainScreenViewModel(app.container.repository) }

    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        // Short, minimal transitions. Pop and predictive-back must be set too: the library
        // defaults are 700ms slides, which made going back from the player feel slow.
        transitionSpec = {
            (fadeIn(tween(160, easing = FastOutSlowInEasing)) + scaleIn(tween(160, easing = FastOutSlowInEasing), initialScale = 0.97f))
                .togetherWith(fadeOut(tween(120)))
        },
        popTransitionSpec = {
            fadeIn(tween(140)).togetherWith(fadeOut(tween(120)))
        },
        predictivePopTransitionSpec = {
            fadeIn(tween(140)).togetherWith(fadeOut(tween(120)))
        },
        entryProvider =
            entryProvider {
                entry<Home> {
                    if (isTv) {
                        TvHomeScreen(
                            viewModel = viewModel,
                            onItemClick = { backStack.add(Player) },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        HomeScreen(
                            viewModel = viewModel,
                            onItemClick = { backStack.add(Player) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                entry<Player> {
                    PlayerScreen(
                        viewModel = viewModel,
                        onBack = { backStack.removeLastOrNull() },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            },
    )
}
