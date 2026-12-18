package com.snapspend.app.ui

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.snapspend.app.ui.theme.LocalSnapPalette

/**
 * Screen changes, iPhone style (D128). Navigation Compose's default is a 700 ms crossfade, which
 * made going back feel slow. Now a new screen slides in from the right edge over the whole width,
 * with no fade, while the screen behind moves a third of the way left. Going back is the same in
 * reverse, and the back gesture drags it with the finger. Switching between bottom bar tabs has no
 * animation, as on an iPhone.
 */
private const val SLIDE_MS = 350

/** Fast start, long soft stop, close to the iPhone's push. */
private val IosEasing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1f)

private val tabRoutes = listOf(HomeRoute::class, LogRoute::class, InsightsRoute::class, SettingsRoute::class, ItemsRoute::class)

private fun NavBackStackEntry.isTab(): Boolean = tabRoutes.any { destination.hasRoute(it) }

private fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenTabs(): Boolean = initialState.isTab() && targetState.isTab()

private fun <T> slideSpec() = tween<T>(SLIDE_MS, easing = IosEasing)

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.snapEnter(): EnterTransition =
    if (betweenTabs()) EnterTransition.None else slideInHorizontally(slideSpec()) { it }

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.snapExit(): ExitTransition =
    if (betweenTabs()) ExitTransition.None else slideOutHorizontally(slideSpec()) { -it / 3 }

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.snapPopEnter(): EnterTransition =
    if (betweenTabs()) EnterTransition.None else slideInHorizontally(slideSpec()) { -it / 3 }

internal fun AnimatedContentTransitionScope<NavBackStackEntry>.snapPopExit(): ExitTransition =
    if (betweenTabs()) ExitTransition.None else slideOutHorizontally(slideSpec()) { it }

/**
 * A destination on the app's background, so two screens sliding over each other never show
 * through (not every screen paints its own background).
 */
internal inline fun <reified T : Any> NavGraphBuilder.screen(
    noinline content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) {
    composable<T> { entry ->
        val scope = this
        Box(modifier = Modifier.fillMaxSize().background(LocalSnapPalette.current.canvas)) {
            scope.content(entry)
        }
    }
}
