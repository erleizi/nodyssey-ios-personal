package io.github.nodyssey.ui.navigation

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavKey
import io.github.nodyssey.NotificationsKey
import io.github.nodyssey.PostListKey
import io.github.nodyssey.ProfileKey
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.tab_home
import io.github.nodyssey.ui.resources.tab_notifications
import io.github.nodyssey.ui.resources.tab_profile
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The two visible tabs, plus the former notification destination kept for launch compatibility.
 *
 * 搜索 used to be a fourth. It is now reached from 首页's own app bar and lives on 首页's stack, which
 * is where a search started from the feed belongs: Back returns to the list it was started from
 * instead of to whatever the search tab was last left showing.
 *
 * Selected items switch to the filled icon rather than only changing colour — Material 3's own
 * "expressive" signal, and the one that still reads at a glance on a small dark screen.
 */
enum class TopLevelDestination(
    val key: NavKey,
    val label: StringResource,
    val selectedIcon: ImageVector,
    val icon: ImageVector,
) {
    HOME(PostListKey, Res.string.tab_home, Icons.Filled.Home, Icons.Outlined.Home),
    NOTIFICATIONS(
        NotificationsKey,
        Res.string.tab_notifications,
        Icons.Filled.Notifications,
        Icons.Outlined.Notifications,
    ),
    PROFILE(ProfileKey, Res.string.tab_profile, Icons.Filled.Person, Icons.Outlined.Person),
    ;

    companion object {
        /** Only these destinations own visible tabs and independent root stacks. */
        val visibleTabs: List<TopLevelDestination> = listOf(HOME, PROFILE)

        fun forKey(key: NavKey?): TopLevelDestination? = visibleTabs.firstOrNull { it.key == key }

        /** Compatibility for callers that still request the former notification tab. */
        fun tabFor(destination: TopLevelDestination): TopLevelDestination =
            if (destination == NOTIFICATIONS) HOME else destination
    }
}

/**
 * The two visible items, described once for whichever form the window calls for.
 *
 * `NavigationSuiteScaffold` picks the bar, the rail or the drawer from the actual window size, so
 * this deliberately does not build a `NavigationBar` itself — on a tablet or an unfolded foldable a
 * bar pinned to the bottom edge is both wrong and, under targetSdk 36, unavoidable to end up in.
 *
 * Icons carry no `contentDescription` on purpose: the item merges its label into one semantics node
 * and the label is already the accessible name, so describing the icon as well makes TalkBack say
 * everything twice.
 *
 * The glyph and the label are a step under Material's (20dp, 11sp), as the Lean round's 2a draws the
 * bar. The indicator is not sized separately: Material pads it around the icon, so it shrinks with it.
 */
@Composable
fun NodysseyNavigationItems(
    current: TopLevelDestination?,
    onSelect: (TopLevelDestination) -> Unit,
) {
    TopLevelDestination.visibleTabs.forEach { destination ->
        val selected = destination == current
        NavigationSuiteItem(
            selected = selected,
            onClick = { onSelect(destination) },
            icon = {
                Icon(
                    imageVector = if (selected) destination.selectedIcon else destination.icon,
                    contentDescription = null,
                    modifier = Modifier.size(NavigationIconSize),
                )
            },
            label = {
                Text(
                    text = stringResource(destination.label),
                    // Chrome, sized with the bar rather than with the reading size.
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                )
            },
            // Colours are left at the Material defaults deliberately. The previous hand-written set
            // spelled out secondaryContainer / onSecondaryContainer / onSurfaceVariant — which is
            // exactly what the defaults already resolve to off this app's own colour scheme. Saying
            // it twice only created a second place for the rail and the bar to disagree.
        )
    }
}

/** Match the existing badge contract: no zero badge, and at most two digits. */
internal fun notificationBadgeText(unreadCount: Int): String? =
    unreadCount.takeIf { it > 0 }?.coerceAtMost(99)?.toString()

private val NavigationIconSize = 20.dp
