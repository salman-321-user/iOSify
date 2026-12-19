package com.msalman.iosify.overlay

import android.content.Intent
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.Airplay
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenLockRotation
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.msalman.iosify.ui.ios.IOSColors
import com.msalman.iosify.ui.ios.BatteryGlyph
import com.msalman.iosify.ui.ios.SignalGlyph
import com.msalman.iosify.ui.ios.WifiGlyph
import com.msalman.iosify.ui.ios.rememberBatteryState
import com.msalman.iosify.ui.ios.rememberNetState
import com.msalman.iosify.ui.ios.bouncyClick
import com.msalman.iosify.ui.ios.pointerSwallow
import com.msalman.iosify.ui.ios.rememberStatusBarHeight
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Over a blurred screen iOS tiles are dark glass; without blur (older phones) they need to be lighter to show.
private val LocalModuleColor = staticCompositionLocalOf { Color.White.copy(alpha = 0.14f) }
private val ModuleColor: Color @Composable get() = LocalModuleColor.current
private val OffCircle = Color.White.copy(alpha = 0.2f)
private val ModuleShape = RoundedCornerShape(22.dp)

@Composable
fun ControlCenter(actions: ControlActions, blurred: Boolean, onClosed: () -> Unit) {
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) { progress.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 380f)) }
    // Settings can change behind our back (e.g. in a panel we opened), so re-read them every second.
    LaunchedEffect(Unit) {
        while (true) {
            delay(1500)
            tick++
        }
    }

    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            progress.animateTo(0f, tween(200))
            onClosed()
        }
    }

    fun open(intent: Intent) {
        actions.start(intent)
        close()
    }

    val state = remember(tick) { actions.snapshot() }
    var brightness by remember { mutableFloatStateOf(actions.brightness()) }
    var volume by remember { mutableFloatStateOf(actions.volume()) }
    var torch by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val callback = actions.registerTorch { torch = it }
        onDispose { actions.unregisterTorch(callback) }
    }

    val p = progress.value
    val statusH = rememberStatusBarHeight()
    CompositionLocalProvider(
        LocalModuleColor provides if (blurred) Color.Black.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.14f)
    ) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = (if (blurred) 0.4f else 0.8f) * p.coerceIn(0f, 1f)))
            .pointerInput(Unit) { detectTapGestures { close() } }
            .pointerInput(Unit) {
                var dy = 0f
                detectVerticalDragGestures(
                    onDragStart = { dy = 0f },
                    onDragEnd = { if (dy < -60.dp.toPx()) close() },
                ) { _, amount -> dy += amount }
            }
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = statusH + 8.dp, start = 22.dp, end = 22.dp)
                .graphicsLayer {
                    alpha = p.coerceIn(0f, 1f)
                    val s = 0.9f + 0.1f * p
                    scaleX = s
                    scaleY = s
                    translationY = -60.dp.toPx() * (1f - p)
                    transformOrigin = TransformOrigin(1f, 0f)
                }
        ) {
            HeaderRow(state.carrier)

            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val gap = 14.dp
                val unit = (maxWidth - gap * 3) / 4
                val double = unit * 2 + gap
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        Module(double, double) {
                            val d = (double - 28.dp - 12.dp) / 2
                            Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    CircleToggle(Icons.Filled.AirplanemodeActive, state.airplane, IOSColors.Orange, d) {
                                        open(actions.intentAirplane())
                                    }
                                    CircleToggle(Icons.Filled.SignalCellularAlt, state.cellular, IOSColors.Green, d) {
                                        open(actions.intentMobileData())
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    CircleToggle(Icons.Filled.Wifi, state.wifi, IOSColors.Blue, d) {
                                        if (actions.toggleWifiDirect()) tick++ else open(actions.intentWifi())
                                    }
                                    CircleToggle(Icons.Filled.Bluetooth, state.bluetooth, IOSColors.Blue, d) {
                                        if (actions.toggleBluetoothDirect()) tick++ else open(actions.intentBluetooth())
                                    }
                                }
                            }
                        }
                        MediaModule(double, state.musicActive) { code ->
                            actions.mediaKey(code)
                            scope.launch { delay(350); tick++ }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                ToggleTile(unit, Icons.Filled.ScreenLockRotation, state.rotationLocked, IOSColors.Red) {
                                    if (actions.toggleRotationLock()) tick++ else open(actions.intentWriteSettings())
                                }
                                ToggleTile(unit, Icons.Filled.Cast) { open(actions.intentCast()) }
                            }
                            FocusTile(double, unit, state.dnd) {
                                if (actions.toggleDnd()) tick++ else open(actions.intentDndAccess())
                            }
                        }
                        VerticalSlider(unit, double, brightness, Icons.Filled.LightMode) { v ->
                            if (!actions.canWriteSettings) {
                                open(actions.intentWriteSettings())
                            } else {
                                brightness = v
                                actions.setBrightness(v)
                            }
                        }
                        VerticalSlider(
                            unit, double, volume,
                            if (volume < 0.01f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        ) { v ->
                            volume = v
                            actions.setVolume(v)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        ToggleTile(unit, Icons.Filled.FlashlightOn, torch, IOSColors.Blue) { actions.setTorch(!torch) }
                        ToggleTile(unit, Icons.Filled.Timer) { open(actions.intentTimer()) }
                        ToggleTile(unit, Icons.Filled.Calculate) {
                            actions.openCalculator()
                            close()
                        }
                        ToggleTile(unit, Icons.Filled.PhotoCamera) { open(actions.intentCamera()) }
                    }
                }
            }
        }
    }
    }
}

/** Like iOS: signal, carrier and Wi-Fi on the left, battery percentage on the right. */
@Composable
private fun HeaderRow(carrier: String) {
    val net by rememberNetState()
    val battery by rememberBatteryState()
    Row(
        Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (net.hasSim) {
            SignalGlyph(net.cellLevel, Color.White)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            carrier.ifBlank { net.carrier }, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (net.wifi) {
            Spacer(Modifier.width(6.dp))
            WifiGlyph(net.wifiLevel, Color.White)
        }
        Spacer(Modifier.weight(1f))
        Text("${battery.level}%", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(6.dp))
        BatteryGlyph(battery, Color.White)
    }
}

/** Translucent tile background. It swallows taps so tapping a tile's empty area doesn't close Control Center. */
@Composable
private fun Module(width: Dp, height: Dp, content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier.size(width, height).clip(ModuleShape).background(ModuleColor).pointerSwallow(),
        content = content,
    )
}

@Composable
private fun CircleToggle(icon: ImageVector, active: Boolean, color: Color, diameter: Dp, onClick: () -> Unit) {
    Box(
        Modifier
            .size(diameter)
            .bouncyClick(onClick = onClick)
            .clip(CircleShape)
            .background(if (active) color else OffCircle),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(diameter * 0.48f))
    }
}

@Composable
private fun MediaModule(size: Dp, playing: Boolean, onKey: (Int) -> Unit) {
    Module(size, size) {
        Icon(
            Icons.Filled.Airplay, contentDescription = null, tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(20.dp),
        )
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            Text(
                if (playing) "Playing" else "Not Playing",
                color = Color.White.copy(alpha = if (playing) 1f else 0.75f),
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlainIconButton(Icons.Filled.SkipPrevious, 30.dp) { onKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
                PlainIconButton(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, 38.dp) {
                    onKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                }
                PlainIconButton(Icons.Filled.SkipNext, 30.dp) { onKey(KeyEvent.KEYCODE_MEDIA_NEXT) }
            }
            Spacer(Modifier.weight(0.8f))
        }
    }
}

@Composable
private fun PlainIconButton(icon: ImageVector, size: Dp, onClick: () -> Unit) {
    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size).bouncyClick(onClick = onClick))
}

@Composable
private fun ToggleTile(
    size: Dp,
    icon: ImageVector,
    active: Boolean = false,
    activeTint: Color = Color.Black,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(size)
            .bouncyClick(onClick = onClick)
            .clip(ModuleShape)
            .background(if (active) Color.White else ModuleColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (active) activeTint else Color.White, modifier = Modifier.size(size * 0.36f))
    }
}

@Composable
private fun FocusTile(width: Dp, height: Dp, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(width, height)
            .bouncyClick(onClick = onClick)
            .clip(ModuleShape)
            .background(if (active) Color.White else ModuleColor)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(height * 0.5f).clip(CircleShape).background(if (active) IOSColors.Indigo else OffCircle),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Bedtime, null, tint = Color.White, modifier = Modifier.size(height * 0.28f))
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    if (active) "Do Not Disturb" else "Focus",
                    color = if (active) Color.Black else Color.White,
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (active) Text("On", color = IOSColors.Gray, fontSize = 12.sp)
            }
        }
    }
}

/** Tall iOS slider: drag anywhere on it, or tap to jump. White fill grows from the bottom. */
@Composable
private fun VerticalSlider(width: Dp, height: Dp, value: Float, icon: ImageVector, onChange: (Float) -> Unit) {
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    Box(
        Modifier
            .size(width, height)
            .clip(RoundedCornerShape(24.dp))
            .background(ModuleColor)
            .pointerInput(Unit) {
                detectTapGestures { pos -> change((1f - pos.y / size.height).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                var v = 0f
                detectVerticalDragGestures(onDragStart = { v = current }) { c, dy ->
                    c.consume()
                    v = (v - dy / size.height).coerceIn(0f, 1f)
                    change(v)
                }
            }
    ) {
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(value.coerceIn(0f, 1f))
                .background(Color.White)
        )
        Icon(
            icon, contentDescription = null,
            tint = if (value > 0.16f) IOSColors.Gray else Color.White,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp).size(26.dp),
        )
    }
}
