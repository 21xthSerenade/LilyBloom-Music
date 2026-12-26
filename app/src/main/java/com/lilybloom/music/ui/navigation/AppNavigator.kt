package com.lilybloom.music.ui.navigation

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.screens.SettingsCategory
import com.lilybloom.music.ui.screens.SettingsChoiceKind

/** One route on the stack. */
data class RouteEntry(val id: Long, val route: AppRoute, val detailDepth: Int)

/** The one back stack the whole app navigates by. */
@Stable
class AppNavigator(
    private val detailDepth: () -> Int,
    private val popDetail: () -> Boolean,
    private val clearDetails: () -> Unit,
    private val onStackChanged: (List<AppRoute>) -> Unit = {},
) {
    private val stack = mutableStateListOf<RouteEntry>()

    private var nextId = System.currentTimeMillis()

    /** Every route on the stack, bottom first. */
    val entries: List<RouteEntry> get() = stack

    /** The route on screen, or null when a release page or the tab itself is. */
    fun visibleEntry(depth: Int = detailDepth()): RouteEntry? =
        stack.lastOrNull()?.takeIf { depth <= it.detailDepth }

    fun visibleRoute(depth: Int = detailDepth()): AppRoute? = visibleEntry(depth)?.route

    /** Whether [route] is anywhere on the stack, on screen or under something. */
    operator fun contains(route: AppRoute): Boolean = stack.any { it.route == route }

    /** Opens [route] over whatever is on screen. */
    fun push(route: AppRoute) {
        val depth = detailDepth()
        if (visibleRoute(depth) == route) return
        stack += RouteEntry(nextId++, route, depth)
        notifyStackChanged()
    }

    /** Restore saved routes once, at detail depth zero. */
    fun restore(routes: List<AppRoute>) {
        if (stack.isNotEmpty() || routes.isEmpty()) return
        routes.forEach { stack += RouteEntry(nextId++, it, 0) }
    }

    private fun notifyStackChanged() {
        onStackChanged(stack.map { it.route })
    }

    /** Opens a path of routes, each over the one before. */
    fun pushAll(vararg routes: AppRoute) {
        if (routes.isEmpty() || visibleRoute() == routes.last()) return
        routes.forEach(::push)
    }

    /** One step back: the release page or route on top is closed. */
    fun pop(): Boolean {
        val top = stack.lastOrNull()
        if (detailDepth() > (top?.detailDepth ?: 0)) return popDetail()
        if (top == null) return false
        stack.removeAt(stack.lastIndex)
        notifyStackChanged()
        return true
    }

    /** Back to the bare tab: every route and every release page closed. */
    fun clear() {
        stack.clear()
        clearDetails()
        notifyStackChanged()
    }

    /** Clears everything, then opens [routes] from the bare tab. */
    fun reset(vararg routes: AppRoute) {
        clear()
        routes.forEach(::push)
    }

    /** Release pages can go without back being pressed. */
    fun onDetailStackShrunk(depth: Int) {
        for (i in stack.indices) {
            val entry = stack[i]
            if (entry.detailDepth > depth) stack[i] = entry.copy(detailDepth = depth)
        }
    }
}

/** What fills the page area: the key the page switcher animates between. */
sealed interface AppDestination {
    /** Also what the page's saved state is held under while it is on the stack. */
    val key: String

    data class Tab(val index: Int) : AppDestination {
        override val key: String get() = "tab:$index"
    }

    data class Route(val entry: RouteEntry) : AppDestination {
        override val key: String get() = "route:${entry.id}"
    }

    /** Keyed by browse id alone, as the page's hoisted list state is. */
    data class Release(val browseId: String) : AppDestination {
        override val key: String get() = browseId
    }
}
