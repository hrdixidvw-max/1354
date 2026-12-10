package com.example.iosstyle

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.addCallback
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** PIN хранится только в виде соленого SHA-256 хеша. */
object PinStore {
    private fun p(c: Context) = c.getSharedPreferences("lock", Context.MODE_PRIVATE)
    private fun hash(pin: String, salt: String) = MessageDigest.getInstance("SHA-256")
        .digest((salt + pin).toByteArray()).joinToString("") { "%02x".format(it) }

    fun hasPin(c: Context) = p(c).contains("hash")
    fun length(c: Context) = p(c).getInt("len", 4)
    fun verify(c: Context, pin: String) =
        hash(pin, p(c).getString("salt", "")!!) == p(c).getString("hash", "")
    fun set(c: Context, pin: String) {
        val salt = UUID.randomUUID().toString()
        p(c).edit().putString("salt", salt).putString("hash", hash(pin, salt)).putInt("len", pin.length).apply()
    }
}

/** Слушает выключение экрана и показывает наш экран блокировки. */
class LockService : Service() {
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            c.startActivity(
                Intent(c, LockActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        }
    }

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("lock", "Экран блокировки", NotificationManager.IMPORTANCE_MIN))
        val n = Notification.Builder(this, "lock")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("Экран блокировки активен").build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
        ContextCompat.registerReceiver(this, receiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(i: Intent?, f: Int, s: Int) = START_STICKY
    override fun onBind(i: Intent?): IBinder? = null
    override fun onDestroy() { unregisterReceiver(receiver); super.onDestroy() }
}

class LockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        enableEdgeToEdge()
        onBackPressedDispatcher.addCallback(this) { /* назад заблокирован */ }
        setContent { LockScreen(onUnlock = { finish() }) }
    }
}

@Composable
fun LockScreen(onUnlock: () -> Unit) {
    val ctx = LocalContext.current
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) { while (true) { now = Date(); delay(1000) } }
    var pinStage by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val len = PinStore.length(ctx)

    fun press(d: String) {
        error = false
        val next = entered + d
        if (next.length < len) { entered = next; return }
        if (PinStore.verify(ctx, next)) onUnlock() else { error = true; entered = "" }
    }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f))) {
        if (!pinStage) {
            Column(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                    .pointerInput(Unit) {
                        var total = 0f
                        detectVerticalDragGestures(
                            onDragStart = { total = 0f },
                            onVerticalDrag = { _, dy -> total += dy },
                            onDragEnd = { if (total < -200f) { if (PinStore.hasPin(ctx)) pinStage = true else onUnlock() } }
                        )
                    }
                    .padding(top = 72.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now), color = Color.White, fontSize = 20.sp)
                Text(SimpleDateFormat("H:mm", Locale.getDefault()).format(now), color = Color.White, fontSize = 96.sp, fontWeight = FontWeight.Light)
                Spacer(Modifier.weight(1f))
                Text("Проведите вверх, чтобы разблокировать", color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, modifier = Modifier.padding(bottom = 24.dp))
            }
        } else {
            Column(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(top = 64.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(if (error) "Неверный PIN" else "Введите код-пароль", color = Color.White, fontSize = 20.sp)
                Row(Modifier.padding(vertical = 28.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    repeat(len) { i ->
                        Box(Modifier.size(14.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i < entered.length) 1f else 0.3f)))
                    }
                }
                listOf("123", "456", "789").forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        row.forEach { PadKey(it.toString()) { press(it.toString()) } }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    PadKey("Отмена", plain = true, small = true) { pinStage = false; entered = "" }
                    PadKey("0") { press("0") }
                    PadKey("⌫", plain = true) { if (entered.isNotEmpty()) entered = entered.dropLast(1) }
                }
            }
        }
    }
}

@Composable
private fun PadKey(label: String, plain: Boolean = false, small: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(78.dp).clip(CircleShape)
            .background(if (plain) Color.Transparent else Color.White.copy(alpha = 0.2f))
            .clickable(onClick = onClick),
        Alignment.Center
    ) { Text(label, color = Color.White, fontSize = if (small) 16.sp else 30.sp) }
}

/** Блок настроек экрана блокировки для меню кастомизации. */
@Composable
fun LockSettingsSection() {
    val ctx = LocalContext.current
    val p = remember { ctx.getSharedPreferences("lock", Context.MODE_PRIVATE) }
    var on by remember { mutableStateOf(p.getBoolean("enabled", false)) }
    var showPin by remember { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Экран блокировки как на iPhone", Modifier.weight(1f))
        Switch(on, { want ->
            if (want) {
                if (!Settings.canDrawOverlays(ctx)) {
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                } else {
                    ContextCompat.startForegroundService(ctx, Intent(ctx, LockService::class.java))
                    on = true; p.edit().putBoolean("enabled", true).apply()
                }
            } else {
                ctx.stopService(Intent(ctx, LockService::class.java))
                on = false; p.edit().putBoolean("enabled", false).apply()
            }
        })
    }
    OutlinedButton({ showPin = true }, Modifier.fillMaxWidth()) {
        Text(if (PinStore.hasPin(ctx)) "Сменить PIN" else "Установить PIN")
    }
    if (showPin) PinDialog { showPin = false }
}

@Composable
private fun PinDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var old by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("PIN экрана блокировки") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (PinStore.hasPin(ctx)) PinField("Старый PIN", old) { old = it }
                PinField("Новый PIN (4–6 цифр)", new) { new = it }
                err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton({
                when {
                    PinStore.hasPin(ctx) && !PinStore.verify(ctx, old) -> err = "Старый PIN неверный"
                    new.length !in 4..6 -> err = "Нужно 4–6 цифр"
                    else -> { PinStore.set(ctx, new); onDismiss() }
                }
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Отмена") } }
    )
}

@Composable
private fun PinField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, { if (it.length <= 6 && it.all(Char::isDigit)) onChange(it) },
        label = { Text(label) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
    )
}
