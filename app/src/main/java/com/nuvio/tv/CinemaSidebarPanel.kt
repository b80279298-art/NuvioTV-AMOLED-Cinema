package com.nuvio.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.ui.components.GlassSnapshot
import com.nuvio.tv.ui.components.LightweightBoxCard
import com.nuvio.tv.ui.components.ProfileAvatarCircle
import com.nuvio.tv.ui.components.glassPanel
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.theme.CinemaIcons
import com.nuvio.tv.ui.theme.CinemaTokens

private val ItemHeight = 36.dp
private val ItemGap = 2.dp
private val HeaderHeight = 40.dp

/**
 * The Cinema sidebar: one frosted panel with a single white pill that glides to whichever entry has
 * focus. The pill is drawn behind the list, so moving it never re-lays out the entries.
 */
@Composable
internal fun CinemaSidebarPanel(
    drawerItems: List<DrawerItem>,
    selectedDrawerRoute: String?,
    /** Index into [drawerItems]; the profile entry is `drawerItems.size`. */
    focusedIndex: Int,
    focusEnabled: Boolean,
    glass: State<GlassSnapshot?>,
    drawerItemFocusRequesters: Map<String, FocusRequester>,
    onDrawerItemFocused: (Int) -> Unit,
    onDrawerItemClick: (String) -> Unit,
    activeProfileName: String,
    activeProfileColorHex: String,
    activeProfileAvatarImageUrl: String?,
    showProfileSelector: Boolean,
    onSwitchProfile: () -> Unit
) {
    val showProfile = showProfileSelector && activeProfileName.isNotEmpty()
    val selectedIndex = drawerItems.indexOfFirst { it.route == selectedDrawerRoute }.coerceAtLeast(0)
    val listTarget = focusedIndex.takeIf { it in drawerItems.indices }
    val pillPosition = remember { Animatable((listTarget ?: selectedIndex).toFloat()) }
    LaunchedEffect(listTarget) {
        if (listTarget != null) {
            pillPosition.animateTo(listTarget.toFloat(), tween(200, easing = FastOutSlowInEasing))
        }
    }
    val pillAlpha = animateFloatAsState(if (listTarget != null) 1f else 0f, tween(160), label = "sidebarPill")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(glass, RoundedCornerShape(24.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        if (showProfile) {
            val profileFocused = focusedIndex == drawerItems.size
            SidebarEntry(
                label = activeProfileName,
                highlighted = profileFocused,
                current = false,
                ownPill = true,
                height = HeaderHeight,
                focusEnabled = focusEnabled,
                role = Role.Button,
                onFocused = { onDrawerItemFocused(drawerItems.size) },
                onClick = onSwitchProfile
            ) {
                ProfileAvatarCircle(
                    name = activeProfileName,
                    colorHex = activeProfileColorHex,
                    size = 26.dp,
                    avatarImageUrl = activeProfileAvatarImageUrl,
                    imageCrossfade = false
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().height(HeaderHeight).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(R.drawable.cinema_icon_tile),
                    contentDescription = null,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = EntryStyle,
                    color = Color.White.copy(alpha = 0.7f),
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                SidebarClock()
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val itemPx = ItemHeight.toPx()
                    val stepPx = itemPx + ItemGap.toPx()
                    val radius = CornerRadius(itemPx / 2)
                    // Faint marker for the page you are on, then the moving pill over it.
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.12f),
                        topLeft = Offset(0f, selectedIndex * stepPx),
                        size = Size(size.width, itemPx),
                        cornerRadius = radius
                    )
                    if (pillAlpha.value > 0f) {
                        drawRoundRect(
                            color = CinemaTokens.GlassFocused,
                            topLeft = Offset(0f, pillPosition.value * stepPx),
                            size = Size(size.width, itemPx),
                            cornerRadius = radius,
                            alpha = pillAlpha.value
                        )
                    }
                }
        ) {
            drawerItems.forEachIndexed { index, item ->
                val highlighted = index == listTarget
                SidebarEntry(
                    label = item.label,
                    highlighted = highlighted,
                    current = index == selectedIndex,
                    ownPill = false,
                    height = ItemHeight,
                    focusEnabled = focusEnabled,
                    role = Role.Tab,
                    onFocused = { onDrawerItemFocused(index) },
                    onClick = { onDrawerItemClick(item.route) },
                    modifier = Modifier.focusRequester(drawerItemFocusRequesters.getValue(item.route))
                ) { tint ->
                    val own = when (item.route) {
                        Screen.Home.route -> CinemaIcons.Home
                        Screen.Discover.route -> CinemaIcons.Discover
                        Screen.Search.route -> CinemaIcons.Search
                        Screen.Library.route -> CinemaIcons.Library
                        Screen.Calendar.route -> CinemaIcons.Calendar
                        Screen.Settings.route -> CinemaIcons.Settings
                        else -> null
                    }
                    val icon = own?.let { if (index == selectedIndex) it.solid else it.line } ?: item.icon
                    if (icon != null) {
                        Box(
                            Modifier.size(24.dp).drawBehind { drawCircle(tint, alpha = 0.14f) },
                            contentAlignment = Alignment.Center
                        ) { Icon(icon, null, tint = tint, modifier = Modifier.size(15.dp)) }
                    }
                }
                if (index < drawerItems.lastIndex) Spacer(Modifier.height(ItemGap))
            }
        }
        if (showProfile) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
            ) {
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(R.drawable.cinema_icon_tile),
                    contentDescription = null,
                    modifier = Modifier.size(30.dp)
                )
                SidebarClock()
            }
        }
    }
}

private val EntryStyle = androidx.compose.ui.text.TextStyle(
    fontFamily = com.nuvio.tv.ui.theme.InterFamily,
    fontSize = 13.sp,
    lineHeight = 17.sp,
    fontWeight = FontWeight.Medium
)

/** The time, refreshed as each minute turns. */
@Composable
private fun SidebarClock() {
    val format = android.text.format.DateFormat.getTimeFormat(androidx.compose.ui.platform.LocalContext.current)
    val time by androidx.compose.runtime.produceState(format.format(java.util.Date())) {
        while (true) {
            kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L)
            value = format.format(java.util.Date())
        }
    }
    Text(text = time, style = EntryStyle, color = Color.White.copy(alpha = 0.5f), maxLines = 1)
}

@Composable
private fun SidebarEntry(
    label: String,
    highlighted: Boolean,
    current: Boolean,
    ownPill: Boolean,
    height: Dp,
    focusEnabled: Boolean,
    role: Role,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: @Composable (tint: Color) -> Unit
) {
    val tint by animateColorAsState(
        targetValue = when {
            highlighted -> CinemaTokens.TextOnLight
            current -> CinemaTokens.TextPrimary
            else -> Color.White.copy(alpha = 0.82f)
        },
        animationSpec = tween(200),
        label = "sidebarTint"
    )
    val ownPillAlpha = animateFloatAsState(if (ownPill && highlighted) 1f else 0f, tween(180), label = "profilePill")
    LightweightBoxCard(
        onClick = onClick,
        shape = RoundedCornerShape(height / 2),
        containerColor = Color.Transparent,
        cinemaLift = false,
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .focusProperties { canFocus = focusEnabled }
            .semantics {
                contentDescription = label
                this.role = role
                selected = current
            }
            .drawBehind {
                if (ownPillAlpha.value > 0f) {
                    drawRoundRect(
                        CinemaTokens.GlassFocused,
                        cornerRadius = CornerRadius(size.height / 2),
                        alpha = ownPillAlpha.value
                    )
                }
            }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().align(Alignment.Center).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) { leading(tint) }
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = EntryStyle.copy(
                    fontWeight = if (highlighted || current) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
