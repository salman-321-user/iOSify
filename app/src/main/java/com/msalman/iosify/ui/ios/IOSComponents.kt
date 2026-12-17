package com.msalman.iosify.ui.ios

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object IOSColors {
    val Blue = Color(0xFF0A84FF)
    val Green = Color(0xFF34C759)
    val Red = Color(0xFFFF3B30)
    val Orange = Color(0xFFFF9500)
    val Indigo = Color(0xFF5E5CE6)
    val Purple = Color(0xFFAF52DE)
    val Gray = Color(0xFF8E8E93)
    val Teal = Color(0xFF30B0C7)
}

data class IOSPalette(
    val groupedBackground: Color,
    val cell: Color,
    val label: Color,
    val secondaryLabel: Color,
    val separator: Color,
)

val LightPalette = IOSPalette(Color(0xFFF2F2F7), Color.White, Color.Black, Color(0xFF8A8A8E), Color(0xFFC6C6C8))
val DarkPalette = IOSPalette(Color.Black, Color(0xFF1C1C1E), Color.White, Color(0xFF8D8D93), Color(0xFF38383A))
val LocalIOSPalette = staticCompositionLocalOf { LightPalette }

/** Clickable that shrinks slightly while pressed, the way iOS buttons and tiles react. */
@Composable
fun Modifier.bouncyClick(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, label = "press")
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(source, indication = null, enabled = enabled, onClick = onClick)
}

@Composable
fun IOSSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val offset by animateDpAsState(
        if (checked) 20.dp else 0.dp,
        spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium), label = "thumb",
    )
    val track by animateColorAsState(if (checked) IOSColors.Green else Color(0x29787880), label = "track")
    Box(
        Modifier
            .size(width = 51.dp, height = 31.dp)
            .clip(RoundedCornerShape(50))
            .background(track)
            .clickable(remember { MutableInteractionSource() }, indication = null) { onCheckedChange(!checked) }
            .padding(2.dp)
    ) {
        Box(
            Modifier
                .offset(x = offset)
                .size(27.dp)
                .shadow(3.dp, CircleShape)
                .background(Color.White, CircleShape)
        )
    }
}

@Composable
fun IOSSection(
    header: String? = null,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalIOSPalette.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        if (header != null) {
            Text(
                header, color = palette.secondaryLabel, fontSize = 13.sp,
                modifier = Modifier.padding(start = 16.dp, bottom = 7.dp, top = 22.dp),
            )
        } else {
            Spacer(Modifier.height(30.dp))
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(palette.cell), content = content)
        if (footer != null) {
            Text(
                footer, color = palette.secondaryLabel, fontSize = 13.sp, lineHeight = 17.sp,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp),
            )
        }
    }
}

/** One Settings-style row: coloured icon tile, title, optional value text or trailing control, chevron. */
@Composable
fun IOSRow(
    title: String,
    icon: ImageVector? = null,
    iconBackground: Color = IOSColors.Gray,
    value: String? = null,
    valueColor: Color? = null,
    titleColor: Color? = null,
    chevron: Boolean = false,
    divider: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = LocalIOSPalette.current
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(start = 16.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Box(
                    Modifier.size(29.dp).clip(RoundedCornerShape(7.dp)).background(iconBackground),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
                }
                Spacer(Modifier.width(14.dp))
            }
            Text(title, color = titleColor ?: palette.label, fontSize = 17.sp, modifier = Modifier.weight(1f))
            if (value != null) {
                Text(value, color = valueColor ?: palette.secondaryLabel, fontSize = 17.sp)
            }
            trailing?.invoke()
            if (chevron) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                    tint = palette.secondaryLabel.copy(alpha = 0.6f), modifier = Modifier.size(24.dp),
                )
            }
        }
        if (divider) {
            Box(
                Modifier
                    .padding(start = if (icon != null) 59.dp else 16.dp)
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(palette.separator)
            )
        }
    }
}

data class AlertButton(
    val text: String,
    val destructive: Boolean = false,
    val bold: Boolean = false,
    val onClick: () -> Unit = {},
)

/** iOS alert with stacked buttons. Every button also dismisses it. */
@Composable
fun IOSAlert(title: String, message: String?, buttons: List<AlertButton>, onDismiss: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .pointerSwallow(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.width(270.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xF5F2F2F2)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                title, color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 19.dp),
            )
            if (message != null) {
                Text(
                    message, color = Color.Black, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 17.sp,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp),
                )
            }
            Spacer(Modifier.height(19.dp))
            buttons.forEach { button ->
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(Color(0x4D3C3C43)))
                Text(
                    button.text,
                    color = if (button.destructive) IOSColors.Red else Color(0xFF007AFF),
                    fontSize = 17.sp,
                    fontWeight = if (button.bold) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onDismiss(); button.onClick() }
                        .padding(vertical = 11.dp),
                )
            }
        }
    }
}

/** Eats taps so they don't reach what is underneath. */
fun Modifier.pointerSwallow(): Modifier = pointerInput(Unit) { detectTapGestures { } }

/** iOS search field for dark, wallpaper backgrounds. */
@Composable
fun IOSSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    onSubmit: () -> Unit = {},
) {
    Row(
        modifier
            .height(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.2f))
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(6.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) Text(placeholder, color = Color.White.copy(alpha = 0.6f), fontSize = 17.sp)
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
                cursorBrush = SolidColor(IOSColors.Blue),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                Icons.Filled.Cancel, contentDescription = "Clear",
                tint = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.size(18.dp).clickable { onQueryChange("") },
            )
        }
    }
}
