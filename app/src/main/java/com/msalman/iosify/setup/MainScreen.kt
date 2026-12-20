package com.msalman.iosify.setup

import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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

private val Secondary = Color(0xFF9A9AA2)
private val CardDark = Color(0xFF1C1C1E)

/**
 * The whole iOSify app: pick a wallpaper and convert, finish the few switches Android insists on,
 * and later go back to Android with one button.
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
        value = WallpaperMaker.previews(with(density) { 150.dp.roundToPx() }).map { it.asImageBitmap() }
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

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0C0C14), Color.Black)))
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.padding(start = 20.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.iosify_logo), contentDescription = null, modifier = Modifier.size(46.dp))
                Spacer(Modifier.width(10.dp))
                Text("iOSify", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
            when {
                !iphoneMode -> PickerContent(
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

                next != null -> StepsContent(
                    next,
                    skipped = skipped,
                    onSkip = {
                        skipGestures = true
                        launchedStep = null
                        PhoneMode.nextStep(context, setOf(PhoneMode.Step.GESTURES))?.let(::startStep)
                            ?: PhoneMode.goHome(context)
                    },
                    onContinue = { startStep(next) },
                    onAppInfo = { runCatching { context.startActivity(PhoneMode.appInfoIntent(context)) } },
                    onCancel = ::backToAndroid,
                    busy = busy,
                )

                else -> DoneContent(
                    previews, selected, busy,
                    onSelect = { index ->
                        selected = index
                        scope.launch {
                            val ok = WallpaperMaker.apply(activity, WallpaperMaker.presets[index])
                            if (ok) Prefs.setWallpaperIndex(index)
                            Toast.makeText(context, if (ok) "Wallpaper changed" else "Couldn't set the wallpaper", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onHome = { PhoneMode.goHome(context) },
                    onBack = ::backToAndroid,
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.PickerContent(
    previews: List<ImageBitmap>?,
    selected: Int,
    busy: Boolean,
    onSelect: (Int) -> Unit,
    onConvert: () -> Unit,
) {
    Title("Choose your wallpaper", "Pick one, then tap Convert. You can go back to Android anytime.")
    Spacer(Modifier.height(26.dp))
    WallpaperCarousel(previews, selected, onSelect)
    Spacer(Modifier.weight(1f))
    BigButton("Convert to iPhone", IOSColors.Blue, Color.White, loading = busy, onClick = onConvert)
    Spacer(Modifier.height(20.dp))
}

@Composable
private fun ColumnScope.StepsContent(
    next: PhoneMode.Step,
    skipped: Set<PhoneMode.Step>,
    onSkip: () -> Unit,
    onContinue: () -> Unit,
    onAppInfo: () -> Unit,
    onCancel: () -> Unit,
    busy: Boolean,
) {
    val context = LocalContext.current
    Title("Almost done", "Android asks you to switch these on yourself, just once.")
    Spacer(Modifier.height(22.dp))
    Column(
        Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(CardDark)
    ) {
        PhoneMode.Step.entries.forEachIndexed { i, step ->
            val isSkipped = step in skipped
            val done = !isSkipped && PhoneMode.isDone(context, step)
            val current = step == next
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                done -> IOSColors.Green
                                current -> IOSColors.Blue
                                else -> Color(0xFF3A3A3C)
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    else Text("${i + 1}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        step.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                        color = if (done || current) Color.White else Secondary,
                    )
                    Text(if (done) "Done" else if (isSkipped) "Skipped" else step.detail, fontSize = 14.sp, color = Secondary)
                }
            }
            if (i < PhoneMode.Step.entries.size - 1) {
                Box(Modifier.padding(start = 60.dp).fillMaxWidth().height(0.5.dp).background(Color(0xFF38383A)))
            }
        }
    }
    if (next == PhoneMode.Step.GESTURES) {
        Text(
            "Look for it in " + PhoneMode.gestureSettingsPath() + ". Then swipe up from the bottom to go home, " +
                "and swipe in from the side to go back, just like an iPhone.",
            color = Secondary, fontSize = 13.sp, lineHeight = 17.sp,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp),
        )
        Text(
            "Skip this step", color = IOSColors.Blue, fontSize = 15.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 24.dp, top = 8.dp).clickable(onClick = onSkip),
        )
    } else if (next != PhoneMode.Step.HOME) {
        Text(
            "Is the iOSify switch greyed out? Android does that for apps installed from an APK. " +
                "Open App Info, tap \u22EE, choose \u201CAllow restricted settings\u201D, then try again.",
            color = Secondary, fontSize = 13.sp, lineHeight = 17.sp,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp),
        )
        Text(
            "Open App Info", color = IOSColors.Blue, fontSize = 15.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 24.dp, top = 8.dp).clickable(onClick = onAppInfo),
        )
    }
    Spacer(Modifier.weight(1f))
    BigButton("Continue", IOSColors.Blue, Color.White, onClick = onContinue)
    Spacer(Modifier.height(10.dp))
    BigButton("Cancel", Color.Transparent, Secondary, loading = busy, onClick = onCancel)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun ColumnScope.DoneContent(
    previews: List<ImageBitmap>?,
    selected: Int,
    busy: Boolean,
    onSelect: (Int) -> Unit,
    onHome: () -> Unit,
    onBack: () -> Unit,
) {
    Title(
        "Your phone is an iPhone now",
        "Swipe down from the top-right corner for Control Center, and from the top-left for notifications.",
    )
    Spacer(Modifier.height(26.dp))
    Text(
        "Wallpaper", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 20.dp, bottom = 12.dp),
    )
    WallpaperCarousel(previews, selected, onSelect, width = 112.dp)
    Text(
        "Appearance", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 20.dp, top = 26.dp, bottom = 12.dp),
    )
    AppearancePicker()
    Spacer(Modifier.weight(1f))
    BigButton("Go to Home Screen", IOSColors.Blue, Color.White, onClick = onHome)
    Spacer(Modifier.height(10.dp))
    BigButton("Back to Android", CardDark, IOSColors.Red, loading = busy, onClick = onBack)
    Spacer(Modifier.height(20.dp))
}

/** Light / Dark / Automatic (follows the phone's dark theme), like iOS Display & Brightness. */
@Composable
private fun AppearancePicker() {
    val current by Prefs.appearance.collectAsState()
    Row(
        Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardDark)
            .padding(3.dp)
    ) {
        listOf(Appearance.LIGHT to "Light", Appearance.DARK to "Dark", Appearance.AUTO to "Automatic").forEach { (value, label) ->
            val selected = value == current
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) Color(0xFF636366) else Color.Transparent)
                    .clickable { Prefs.setAppearance(value) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, color = Color.White, fontSize = 15.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun Title(title: String, subtitle: String) {
    Text(
        title, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 36.sp,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 26.dp),
    )
    Text(
        subtitle, color = Secondary, fontSize = 15.sp, lineHeight = 20.sp,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp),
    )
}

@Composable
private fun WallpaperCarousel(previews: List<ImageBitmap>?, selected: Int, onSelect: (Int) -> Unit, width: Dp = 150.dp) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(WallpaperMaker.presets) { i, preset ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PhonePreview(previews?.getOrNull(i), i == selected, width) { onSelect(i) }
                Text(
                    preset.name, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp),
                    color = if (i == selected) Color.White else Secondary,
                    fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

/** A wallpaper shown as a little iPhone home screen, drawn at [width] (designed at 150dp). */
@Composable
private fun PhonePreview(image: ImageBitmap?, selected: Boolean, width: Dp, onClick: () -> Unit) {
    val f = width / 150.dp
    val shape = RoundedCornerShape(24.dp * f)
    Box(
        Modifier
            .width(width)
            .aspectRatio(150f / 324f)
            .bouncyClick(onClick = onClick)
            .clip(shape)
            .background(Color(0xFF2C2C2E))
            .border(if (selected) 3.dp else 1.dp, if (selected) IOSColors.Blue else Color.White.copy(alpha = 0.15f), shape)
    ) {
        if (image != null) Image(image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Text(
            "9:41", color = Color.White, fontSize = 11.sp * f, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 18.dp * f, top = 9.dp * f),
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
        if (selected) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(8.dp * f).size(24.dp * f).clip(CircleShape).background(IOSColors.Blue),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(16.dp * f))
            }
        }
    }
}

@Composable
private fun BigButton(text: String, background: Color, content: Color, loading: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .height(56.dp)
            .bouncyClick(enabled = !loading, onClick = onClick)
            .clip(RoundedCornerShape(16.dp))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) CircularProgressIndicator(color = content, strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
        else Text(text, color = content, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}
