package me.aqnya.nekosu.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ui.feice.mochi.navigation.MochiNavigator

/**
 * The Miuix page host. It shares [navigator] with the Mochi host (the route stack is
 * theme-independent); only the page rendering and transition belong to this theme.
 */
@Composable
fun MiuixNavHost(
    navigator: MochiNavigator,
    modifier: Modifier = Modifier,
    content: @Composable (route: String) -> Unit,
) {
    BackHandler(enabled = navigator.canPop) { navigator.pop() }
    AnimatedContent(
        targetState = navigator.current,
        modifier = modifier.fillMaxSize(),
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "miuix-route",
    ) { route ->
        content(route)
    }
}
