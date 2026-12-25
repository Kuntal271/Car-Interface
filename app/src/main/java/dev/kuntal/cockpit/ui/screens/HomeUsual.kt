package dev.kuntal.cockpit.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import dev.kuntal.cockpit.data.HomeContent
import dev.kuntal.cockpit.data.HomeTile
import dev.kuntal.cockpit.ui.components.tap
import dev.kuntal.cockpit.ui.shell.Dest

/**
 * A Home tile's tap (PM item 4). At the usual hour the Maps tile starts the usual trip ([HomeContent.usualGo]), and a long press
 * still opens Maps, as the dock does. Every other tile, and the Maps tile with no usual trip, taps exactly as before.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.tileTap(t: HomeTile, content: HomeContent, onAction: (HomeAction) -> Unit, plain: () -> Unit): Modifier {
    val go = content.usualGo?.takeIf { t == HomeTile.Maps } ?: return tap(plain)
    return combinedClickable(
        role = Role.Button, onClickLabel = "Start ${content.maps.title}", onLongClickLabel = "Open Maps",
        onLongClick = { onAction(HomeAction.Go(Dest.Maps)) },
    ) { onAction(HomeAction.Usual(go)) }
}
