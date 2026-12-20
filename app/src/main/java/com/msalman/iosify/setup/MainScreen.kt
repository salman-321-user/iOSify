package com.msalman.iosify.setup

import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.msalman.iosify.R
import com.msalman.iosify.data.Appearance
import com.msalman.iosify.data.Prefs
import com.msalman.iosify.mode.PhoneMode
import com.msalman.iosify.ui.ios.IOSColors
import com.msalman.iosify.ui.ios.bouncyClick
import com.msalman.iosify.wallpaper.WallpaperMaker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private val Background = Color(0xFF07070B)
private val Secondary = Color(0xFF9A9AA4)
private val Glass = Color.White.copy(alpha = 0.06f)
private val GlassBorder = Color.White.copy(alpha = 0.09f)

/**
 * The whole iOSify app: pick a wallpaper and convert, finish the few switches Android insists on,
 * and later go back to Android with one button. Buttons stay pinned at the bottom and the content
 * above scrolls or resizes, so it fits any screen.
 */
@Composable
fun MainScreen(refreshTick: Int, onRefresh: () -> Unit) {
    val context = LocalContext.current
    val activity = context as Activity
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val iphoneMode by Prefs.iphoneMode.collectAsState()
    val savedWallpaper by Prefs.wallpaperIndex.collectAsState()
    var selected by rememberSaveable { mutableIntStateOf(savedWallpaper) }
    var busy by remember { mutableStateOf(false) }
    var launchedStep by rememberSaveable { mutableStateOf<String?>(null) }
    // Swipe gestures are optional: some phones hide the switch, so the user may skip that step.
    var skipGestures by rememberSaveable { mutableStateOf(false) }
    val skipped = if (skipGestures) setOf(PhoneMode.Step.GESTURES) else emptySet()
    val next = remember(refreshTick, iphoneMode, busy, skipGestures) { if (iphoneMode) PhoneMode.nextStep(context, skipped) else null }

    val previews by produceState<List<ImageBitmap>?>(null) {
        value = WallpaperMaker.previews(with(density) { 240.dp.roundToPx() }).map { it.asImageBitmap() }
    }

    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onRefresh() }

    fun startStep(step: PhoneMode.Step) {
        launchedStep = step.name
        if (step == PhoneMode.Step.HOME && Build.VERSION.SDK_INT >= 29) {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME))
                return
            }
        }
        val intents = if (step == PhoneMode.Step.GESTURES) PhoneMode.gestureSettingsIntents()
        else listOf(PhoneMode.settingsIntent(context, step), Intent(Settings.ACTION_SETTINGS))
        // Try each screen in turn until one opens.
        intents.firstOrNull { intent -> runCatching { context.startActivity(intent) }.isSuccess }
        if (step == PhoneMode.Step.GESTURES) {
            Toast.makeText(context, PhoneMode.gestureSettingsPath(), Toast.LENGTH_LONG).show()
        }
    }

    // Coming back from a settings page: if that switch is now on, go straight to the next one,
    // and once all are on, land on the new iPhone home screen.
    LaunchedEffect(refreshTick) {
        val last = launchedStep ?: return@LaunchedEffect
        if (!iphoneMode) return@LaunchedEffect
        if (PhoneMode.isDone(context, PhoneMode.Step.valueOf(last))) {
            launchedStep = null
            delay(350)
            val n = PhoneMode.nextStep(context, skipped)
            if (n != null) startStep(n) else PhoneMode.goHome(context)
        }
    }

    fun backToAndroid() {
        busy = true
        scope.launch {
            PhoneMode.revert(activity)
            busy = false
            launchedStep = null
            PhoneMode.goHome(context)
        }
    }

    val screen = when {
        !iphoneMode -> 0
        next != null -> 1
        else -> 2
    }

    Box(Modifier.fillMaxSize().background(Background)) {
        Glow(WallpaperMaker.presets[selected.coerceIn(0, WallpaperMaker.presets.lastIndex)])
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            TopBar(converted = screen == 2)
            AnimatedContent(
                targetState = screen,
                transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) },
                modifier = Modifier.weight(1f),
                label = "screen",
            ) { target ->
                Column(Modifier.fillMaxSize()) {
                    when (target) {
                        0 -> PickerContent(
                            previews, selected, busy,
                            onSelect = { selected = it },
                            onConvert = {
                                busy = true
                                scope.launch {
                                    PhoneMode.convert(activity, selected)
                                    busy = false
                                    onRefresh()
                                }
                            },
                        )

                        1 -> next?.let { step ->
                            StepsContent(
                                step,
                                skipped = skipped,
                                busy = busy,
                                onContinue = { startStep(step) },
                                onSkip = {
                                    skipGestures = true
                                    launchedStep = null
                                    PhoneMode.nextStep(context, setOf(PhoneMode.Step.GESTURES))?.let(::startStep)
                                        ?: PhoneMode.goHome(context)
                                },
                                onAppInfo = { runCatching { context.startActivity(PhoneMode.appInfoIntent(context)) } },
                                onCancel = ::backToAndroid,
                            )
                        }

                        else -> DoneContent(
                            previews, selected, savedWallpaper, busy,
                            onSelect = { selected = it },
                            onApplyWallpaper = {
                                val index = selected
                                scope.launch {
                                    val ok = WallpaperMaker.apply(activity, WallpaperMaker.presets[index])
                                    if (ok) Prefs.setWallpaperIndex(index)
                                    Toast.makeText(
                                        context, if (ok) "Wallpaper changed" else "Couldn't set the wallpaper", Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                            onHome = { PhoneMode.goHome(context) },
                            onBack = ::backToAndroid,
                        )
                    }
                }
            }
        }
    }
}

/** Soft colour glow behind everything, tinted by the selected wallpaper. */
@Composable
private fun Glow(preset: WallpaperMaker.Preset) {
    val a by animateColorAsState(Color(preset.blobA), tween(600), label = "glowA")
    val b by animateColorAsState(Color(preset.blobB), tween(600), label = "glowB")
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawCircle(
            Brush.radialGradient(listOf(a.copy(alpha = 0.32f), Color.Transparent), Offset(w * 0.1f, h * 0.12f), w * 0.95f),
            w * 0.95f, Offset(w * 0.1f, h * 0.12f),
        )
        drawCircle(
            Brush.radialGradient(listOf(b.copy(alpha = 0.26f), Color.Transparent), Offset(w * 1.0f, h * 0.62f), w * 1.0f),
            w * 1.0f, Offset(w * 1.0f, h * 0.62f),
        )
    }
}

@Composable
private fun TopBar(converted: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.iosify_logo), contentDescription = null, modifier = Modifier.size(36.dp))
        Spacer(Modifier.width(8.dp))
        Text("iOSify", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)
        Spacer(Modifier.weight(1f))
        if (converted) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(IOSColors.Green.copy(alpha = 0.16f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(IOSColors.Green))
                Spacer(Modifier.width(6.dp))
                Text("iPhone mode", color = IOSColors.Green, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun Heading(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 20.dp)) {
        Text(
            title, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold,
            letterSpacing = (-0.9).sp, lineHeight = 38.sp,
        )
        Text(
            subtitle, color = Secondary, fontSize = 15.5.sp, lineHeight = 21.sp,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

// ---------------------------------------------------------------- 1. Pick a wallpaper

@Composable
private fun ColumnScope.PickerContent(
    previews: List<ImageBitmap>?,
    selected: Int,
    busy: Boolean,
    onSelect: (Int) -> Unit,
    onConvert: () -> Unit,
) {
    Heading(
        "Make it iPhone.",
        "Choose a wallpaper, then convert. You can go back to Android anytime.",
        Modifier.padding(top = 18.dp),
    )
    // The carousel takes whatever height is left, so it fits small and large screens alike.
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        val previewHeight = (maxHeight - 64.dp).coerceIn(180.dp, 470.dp)
        WallpaperCarousel(previews, selected, onSelect, previewHeight)
    }
    BottomBar {
        PrimaryButton("Convert to iPhone", Icons.Filled.PhoneIphone, loading = busy, onClick = onConvert)
        Text(
            "Takes about a minute \u00B7 4 quick switches",
            color = Secondary, fontSize = 13.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        )
    }
}

// ---------------------------------------------------------------- 2. The switches Android requires

private fun stepIcon(step: PhoneMode.Step): Pair<ImageVector, Color> = when (step) {
    PhoneMode.Step.NOTIFICATIONS -> Icons.Filled.Notifications to IOSColors.Red
    PhoneMode.Step.ACCESSIBILITY -> Icons.Filled.Tune to IOSColors.Indigo
    PhoneMode.Step.GESTURES -> Icons.Filled.Swipe to IOSColors.Orange
    PhoneMode.Step.HOME -> Icons.Filled.Home to IOSColors.Blue
}

@Composable
private fun ColumnScope.StepsContent(
    next: PhoneMode.Step,
    skipped: Set<PhoneMode.Step>,
    busy: Boolean,
    onContinue: () -> Unit,
    onSkip: () -> Unit,
    onAppInfo: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val steps = PhoneMode.Step.entries
    val done = steps.map { it !in skipped && PhoneMode.isDone(context, it) }
    val finished = done.count { it } + skipped.size
    val progress by animateFloatAsState(finished.toFloat() / steps.size, tween(500), label = "progress")

    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Heading("Almost there", "Android asks you to turn these on yourself, just once.", Modifier.padding(top = 18.dp))
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("$finished of ${steps.size} done", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("${(progress * 100).toInt()}%", color = Secondary, fontSize = 14.sp)
        }
        Box(
            Modifier
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.1f))
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress.coerceIn(0.02f, 1f))
                    .clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(listOf(IOSColors.Blue, IOSColors.Indigo)))
            )
        }
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            steps.forEachIndexed { i, step ->
                StepCard(step, isDone = done[i], isSkipped = step in skipped, isCurrent = step == next)
            }
        }
        InfoCard(
            if (next == PhoneMode.Step.GESTURES) {
                "Find it in ${PhoneMode.gestureSettingsPath()}. Then swipe up from the bottom to go home and swipe in from the side to go back, like an iPhone."
            } else if (next == PhoneMode.Step.HOME) {
                "Pick \u201CiOSify Home\u201D and make it the default. Your apps stay exactly as they are."
            } else {
                "Switch greyed out? Android does that for apps installed from an APK. Open App Info, tap \u22EE and choose \u201CAllow restricted settings\u201D, then try again."
            },
            action = if (next == PhoneMode.Step.NOTIFICATIONS || next == PhoneMode.Step.ACCESSIBILITY) "Open App Info" to onAppInfo else null,
        )
        Spacer(Modifier.height(12.dp))
    }
    BottomBar {
        PrimaryButton("Continue", Icons.AutoMirrored.Filled.ArrowForward, onClick = onContinue)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (next == PhoneMode.Step.GESTURES) TextAction("Skip this step", Color.White, onSkip)
            Spacer(Modifier.weight(1f))
            if (busy) CircularProgressIndicator(color = Secondary, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            else TextAction("Cancel", Secondary, onCancel)
        }
    }
}

@Composable
private fun StepCard(step: PhoneMode.Step, isDone: Boolean, isSkipped: Boolean, isCurrent: Boolean) {
    val (icon, tint) = stepIcon(step)
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isCurrent) IOSColors.Blue.copy(alpha = 0.12f) else Glass)
            .border(if (isCurrent) 1.5.dp else 1.dp, if (isCurrent) IOSColors.Blue.copy(alpha = 0.8f) else GlassBorder, shape)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(if (isDone || isCurrent) tint else tint.copy(alpha = 0.35f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(23.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                step.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp,
                color = if (isDone || isCurrent) Color.White else Color.White.copy(alpha = 0.6f),
            )
            Text(
                when {
                    isDone -> "Done"
                    isSkipped -> "Skipped"
                    else -> step.detail
                },
                fontSize = 13.5.sp, color = Secondary, lineHeight = 18.sp,
            )
        }
        Spacer(Modifier.width(8.dp))
        when {
            isDone -> Box(
                Modifier.size(26.dp).clip(CircleShape).background(IOSColors.Green),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Check, contentDescription = "Done", tint = Color.White, modifier = Modifier.size(16.dp))
            }
            isCurrent -> Text(
                "Next", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(IOSColors.Blue).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun InfoCard(text: String, action: Pair<String, () -> Unit>?) {
    Row(
        Modifier
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Glass)
            .padding(14.dp),
    ) {
        Icon(Icons.Filled.Info, contentDescription = null, tint = Secondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(text, color = Secondary, fontSize = 13.5.sp, lineHeight = 18.sp)
            if (action != null) {
                Text(
                    action.first, color = IOSColors.Blue, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 8.dp).clickable(onClick = action.second),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 3. Converted

@Composable
private fun ColumnScope.DoneContent(
    previews: List<ImageBitmap>?,
    selected: Int,
    savedWallpaper: Int,
    busy: Boolean,
    onSelect: (Int) -> Unit,
    onApplyWallpaper: () -> Unit,
    onHome: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Box(
            Modifier
                .padding(start = 20.dp, top = 22.dp)
                .size(58.dp)
                .shadow(18.dp, CircleShape, ambientColor = IOSColors.Green, spotColor = IOSColors.Green)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF4CD964), Color(0xFF28A745)))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        Heading("You\u2019re all set", "Your phone now looks and works like an iPhone.", Modifier.padding(top = 14.dp))

        Column(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Tip(Icons.Filled.Tune, IOSColors.Indigo, "Control Center", "Swipe down from the top-right corner")
            Tip(Icons.Filled.Notifications, IOSColors.Red, "Notifications", "Swipe down from the top-left corner")
            Tip(Icons.Filled.Lock, IOSColors.Teal, "Lock Screen", "Swipe up to open your phone")
        }

        SectionTitle("Wallpaper")
        WallpaperCarousel(previews, selected, onSelect, previewHeight = 260.dp)
        if (selected != savedWallpaper) {
            Text(
                "Apply ${WallpaperMaker.presets[selected].name}",
                color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 10.dp)
                    .bouncyClick(onClick = onApplyWallpaper)
                    .clip(RoundedCornerShape(50))
                    .background(IOSColors.Blue)
                    .padding(horizontal = 20.dp, vertical = 9.dp),
            )
        }

        SectionTitle("Appearance")
        AppearancePicker()
        Spacer(Modifier.height(16.dp))
    }
    BottomBar {
        PrimaryButton("Go to Home Screen", Icons.Filled.Home, onClick = onHome)
        Spacer(Modifier.height(10.dp))
        SecondaryButton("Back to Android", IOSColors.Red, loading = busy, onClick = onBack)
    }
}

@Composable
private fun Tip(icon: ImageVector, tint: Color, title: String, detail: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Glass).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(tint), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = Secondary, fontSize = 13.sp)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp,
        modifier = Modifier.padding(start = 20.dp, top = 28.dp, bottom = 12.dp),
    )
}

/** Light / Dark / Automatic (follows the phone's dark theme), like iOS Display & Brightness. */
@Composable
private fun AppearancePicker() {
    val current by Prefs.appearance.collectAsState()
    Row(
        Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Glass)
            .padding(4.dp)
    ) {
        listOf(
            Triple(Appearance.LIGHT, "Light", Icons.Filled.LightMode),
            Triple(Appearance.DARK, "Dark", Icons.Filled.DarkMode),
            Triple(Appearance.AUTO, "Auto", Icons.Filled.AutoMode),
        ).forEach { (value, label, icon) ->
            val isSelected = value == current
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable { Prefs.setAppearance(value) }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(icon, contentDescription = null, tint = if (isSelected) Color.White else Secondary, modifier = Modifier.size(20.dp))
                Text(
                    label, color = if (isSelected) Color.White else Secondary, fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Shared pieces

/**
 * Swipeable wallpaper carousel: the selected one sits large in the middle, its neighbours shrink and
 * fade at the sides. Tapping a neighbour scrolls to it.
 */
@Composable
private fun WallpaperCarousel(previews: List<ImageBitmap>?, selected: Int, onSelect: (Int) -> Unit, previewHeight: Dp) {
    val scope = rememberCoroutineScope()
    val presets = WallpaperMaker.presets
    val pagerState = rememberPagerState(initialPage = selected.coerceIn(0, presets.lastIndex)) { presets.size }
    val select by rememberUpdatedState(onSelect)
    LaunchedEffect(pagerState) { snapshotFlow { pagerState.settledPage }.collect { select(it) } }
    val previewWidth = previewHeight * (150f / 324f)

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val side = ((maxWidth - previewWidth) / 2).coerceAtLeast(0.dp)
            HorizontalPager(
                state = pagerState,
                contentPadding = PaddingValues(horizontal = side),
                pageSpacing = 14.dp,
                modifier = Modifier.fillMaxWidth().height(previewHeight + 12.dp),
            ) { page ->
                val offset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    PhonePreview(
                        previews?.getOrNull(page), previewWidth,
                        Modifier.graphicsLayer {
                            val s = 1f - 0.14f * offset
                            scaleX = s
                            scaleY = s
                            alpha = 1f - 0.5f * offset
                        },
                    ) { scope.launch { pagerState.animateScrollToPage(page) } }
                }
            }
        }
        Text(
            presets[pagerState.currentPage].name, color = Color.White, fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp),
        )
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            presets.indices.forEach { i ->
                val active = i == pagerState.currentPage
                Box(
                    Modifier
                        .height(6.dp)
                        .width(if (active) 18.dp else 6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (active) Color.White else Color.White.copy(alpha = 0.3f))
                )
            }
        }
    }
}

/** A wallpaper shown as a little iPhone home screen, drawn at [width] (designed at 150dp). */
@Composable
private fun PhonePreview(image: ImageBitmap?, width: Dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val f = width / 150.dp
    val shape = RoundedCornerShape(26.dp * f)
    Box(
        modifier
            .width(width)
            .aspectRatio(150f / 324f)
            .shadow(20.dp, shape)
            .bouncyClick(onClick = onClick)
            .clip(shape)
            .background(Color(0xFF2C2C2E))
            .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
    ) {
        if (image != null) Image(image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        // Dynamic Island and time.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 7.dp * f)
                .width(42.dp * f)
                .height(12.dp * f)
                .clip(RoundedCornerShape(50))
                .background(Color.Black)
        )
        Text(
            "9:41", color = Color.White, fontSize = 10.sp * f, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 16.dp * f, top = 6.dp * f),
        )
        Column(
            Modifier.align(Alignment.TopCenter).padding(top = 34.dp * f, start = 14.dp * f, end = 14.dp * f),
            verticalArrangement = Arrangement.spacedBy(12.dp * f),
        ) {
            repeat(4) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp * f)) {
                    repeat(4) {
                        Box(Modifier.size(22.dp * f).clip(RoundedCornerShape(6.dp * f)).background(Color.White.copy(alpha = 0.32f)))
                    }
                }
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(8.dp * f)
                .fillMaxWidth()
                .height(38.dp * f)
                .clip(RoundedCornerShape(14.dp * f))
                .background(Color.White.copy(alpha = 0.26f))
        )
    }
}

/** Pinned area at the bottom for the main buttons; it never scrolls away. */
@Composable
private fun BottomBar(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 14.dp), content = content)
}

@Composable
private fun PrimaryButton(text: String, icon: ImageVector?, loading: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .bouncyClick(enabled = !loading, onClick = onClick)
            .shadow(16.dp, RoundedCornerShape(18.dp), ambientColor = IOSColors.Blue, spotColor = IOSColors.Blue)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF0A84FF), Color(0xFF5E5CE6)))),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
        } else {
            Text(text, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp)
            if (icon != null) {
                Spacer(Modifier.width(8.dp))
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun SecondaryButton(text: String, color: Color, loading: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .bouncyClick(enabled = !loading, onClick = onClick)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) CircularProgressIndicator(color = color, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
        else Text(text, color = color, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TextAction(text: String, color: Color, onClick: () -> Unit) {
    Text(
        text, color = color, fontSize = 15.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp),
    )
}
