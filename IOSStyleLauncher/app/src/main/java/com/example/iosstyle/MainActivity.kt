package com.example.iosstyle

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settings = LauncherSettings(getSharedPreferences("launcher", MODE_PRIVATE))
        setContent { LauncherScreen(settings) }
    }
}

/** Настройки кастомизации (хранятся на устройстве). */
class LauncherSettings(private val p: android.content.SharedPreferences) {
    var cornerPct by mutableIntStateOf(p.getInt("corner", 22)); private set      // 0..50 (50 = круг)
    var iconSize by mutableIntStateOf(p.getInt("size", 60)); private set         // dp
    var columns by mutableIntStateOf(p.getInt("cols", 4)); private set
    var showLabels by mutableStateOf(p.getBoolean("labels", true)); private set
    var darkLabels by mutableStateOf(p.getBoolean("dark", false)); private set

    fun setCorner(v: Int) { cornerPct = v; p.edit().putInt("corner", v).apply() }
    fun setSize(v: Int) { iconSize = v; p.edit().putInt("size", v).apply() }
    fun setColumns(v: Int) { columns = v; p.edit().putInt("cols", v).apply() }
    fun setLabels(v: Boolean) { showLabels = v; p.edit().putBoolean("labels", v).apply() }
    fun setDark(v: Boolean) { darkLabels = v; p.edit().putBoolean("dark", v).apply() }
}

data class AppItem(val label: String, val pkg: String, val icon: ImageBitmap)

suspend fun loadApps(ctx: Context): List<AppItem> = withContext(Dispatchers.Default) {
    val pm = ctx.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    pm.queryIntentActivities(intent, 0)
        .map { AppItem(it.loadLabel(pm).toString(), it.activityInfo.packageName, it.loadIcon(pm).toBitmap(192, 192).asImageBitmap()) }
        .filter { it.pkg != ctx.packageName }
        .distinctBy { it.pkg }
        .sortedBy { it.label.lowercase() }
}

/** Приложения для дока: телефон, сообщения, браузер, камера. */
fun dockPackages(pm: PackageManager): List<String> = listOf(
    Intent(Intent.ACTION_DIAL),
    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING),
    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER),
    Intent(MediaStore.ACTION_IMAGE_CAPTURE)
).mapNotNull { pm.resolveActivity(it, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }
    .filter { it != "android" }.distinct()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LauncherScreen(s: LauncherSettings) {
    val ctx = LocalContext.current
    var apps by remember { mutableStateOf<List<AppItem>>(emptyList()) }
    LaunchedEffect(Unit) { apps = loadApps(ctx) }
    val dockPkgs = remember { dockPackages(ctx.packageManager) }
    val dock = apps.filter { it.pkg in dockPkgs }.take(4)
    val grid = apps.filter { it !in dock }
    val pages = grid.chunked(s.columns * 6).ifEmpty { listOf(emptyList()) }
    val pager = rememberPagerState { pages.size }
    var showSettings by remember { mutableStateOf(false) }
    val textColor = if (s.darkLabels) Color.Black else Color.White

    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onLongPress = { showSettings = true }) }
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            HorizontalPager(pager, Modifier.weight(1f)) { i ->
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    pages[i].chunked(s.columns).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { Box(Modifier.weight(1f), Alignment.Center) { AppIcon(it, s, textColor) } }
                            repeat(s.columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.Center) {
                repeat(pages.size) { i ->
                    Box(
                        Modifier.padding(3.dp).size(7.dp).clip(CircleShape)
                            .background(textColor.copy(alpha = if (i == pager.currentPage) 0.95f else 0.4f))
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(34.dp))
                    .background(Color.White.copy(alpha = 0.25f))
                    .padding(vertical = 14.dp),
                Arrangement.SpaceEvenly
            ) { dock.forEach { AppIcon(it, s, textColor, showLabel = false) } }
        }
    }

    if (showSettings) {
        ModalBottomSheet(onDismissRequest = { showSettings = false }) {
            Column(Modifier.padding(24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Кастомизация", style = MaterialTheme.typography.titleLarge)
                Text("Скругление иконок: ${s.cornerPct}%")
                Slider(s.cornerPct.toFloat(), { s.setCorner(it.toInt()) }, valueRange = 0f..50f)
                Text("Размер иконок: ${s.iconSize} dp")
                Slider(s.iconSize.toFloat(), { s.setSize(it.toInt()) }, valueRange = 44f..76f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Колонок:", Modifier.padding(end = 12.dp))
                    listOf(4, 5).forEach { c ->
                        FilterChip(s.columns == c, { s.setColumns(c) }, { Text("$c") }, Modifier.padding(end = 8.dp))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Подписи", Modifier.weight(1f)); Switch(s.showLabels, s::setLabels)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Тёмный текст (для светлых обоев)", Modifier.weight(1f)); Switch(s.darkLabels, s::setDark)
                }
                LockSettingsSection()
                Button(
                    onClick = { ctx.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                    Modifier.fillMaxWidth()
                ) { Text("Сделать лаунчером по умолчанию") }
            }
        }
    }
}

@Composable
fun AppIcon(app: AppItem, s: LauncherSettings, textColor: Color, showLabel: Boolean = s.showLabels) {
    val ctx = LocalContext.current
    Column(
        Modifier.clickable {
            ctx.packageManager.getLaunchIntentForPackage(app.pkg)?.let { ctx.startActivity(it) }
        },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            app.icon, app.label,
            Modifier.size(s.iconSize.dp)
                .clip(RoundedCornerShape(percent = s.cornerPct))
                .background(Color.White)
        )
        if (showLabel) {
            Text(
                app.label, color = textColor, fontSize = 11.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp).widthIn(max = 72.dp)
            )
        }
    }
}
