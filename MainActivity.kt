package com.busdash.launcher

import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ResolveInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } catch (_: Exception) {
        }

        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(
                    colorScheme = darkColorScheme(
                        background = Color(0xFF0A0E14),
                        surface = Color(0xFF151C26),
                        primary = Color(0xFF00C896),
                        secondary = Color(0xFF38BDF8)
                    )
                ) {
                    BusDashboardApp()
                }
            }
        }
    }
}

@Composable
fun BusDashboardApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("bus_dash_prefs", Context.MODE_PRIVATE) }
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val dpm = remember { context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager }
    val adminComponent = remember { ComponentName(context, AdminReceiver::class.java) }

    var minCharge by remember { mutableIntStateOf(prefs.getInt("min_charge", 20)) }
    var maxCharge by remember { mutableIntStateOf(prefs.getInt("max_charge", 85)) }
    var autoSleepEnabled by remember { mutableStateOf(prefs.getBoolean("auto_sleep", true)) }
    var keepScreenOn by remember { mutableStateOf(prefs.getBoolean("keep_screen_on", true)) }
    var lockOnDisconnect by remember { mutableStateOf(prefs.getBoolean("lock_on_disconnect", false)) }

    var batteryPct by remember { mutableIntStateOf(100) }
    var isCharging by remember { mutableStateOf(false) }
    var isSleepMode by remember { mutableStateOf(false) }

    var showSettings by remember { mutableStateOf(false) }
    var showAppDrawer by remember { mutableStateOf(false) }

    var currentTime by remember { mutableStateOf("--:--") }
    var currentDate by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val locale = Locale("ar")
        val timeFmt = SimpleDateFormat("hh:mm a", locale)
        val dateFmt = SimpleDateFormat("EEEE، d MMMM", locale)
        while (true) {
            try {
                val now = Date()
                currentTime = timeFmt.format(now)
                currentDate = dateFmt.format(now)
            } catch (_: Exception) {
            }
            delay(1000)
        }
    }

    LaunchedEffect(keepScreenOn, isSleepMode) {
        val activity = context as? ComponentActivity ?: return@LaunchedEffect
        try {
            if (keepScreenOn && !isSleepMode) {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            val lp = activity.window.attributes
            lp.screenBrightness = if (isSleepMode) 0.01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            activity.window.attributes = lp
        } catch (_: Exception) {
        }
    }

    DisposableEffect(context, autoSleepEnabled, lockOnDisconnect) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_BATTERY_CHANGED -> {
                        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                        if (level >= 0 && scale > 0) {
                            batteryPct = ((level * 100) / scale).coerceIn(0, 100)
                        }
                        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                        isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                                status == BatteryManager.BATTERY_STATUS_FULL
                    }
                    Intent.ACTION_POWER_DISCONNECTED -> {
                        isCharging = false
                        if (autoSleepEnabled) {
                            isSleepMode = true
                            if (lockOnDisconnect && dpm != null && dpm.isAdminActive(adminComponent)) {
                                try {
                                    dpm.lockNow()
                                } catch (_: Exception) {
                                }
                            }
                        }
                    }
                    Intent.ACTION_POWER_CONNECTED -> {
                        isCharging = true
                        isSleepMode = false
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(receiver, filter)
            }
        } catch (_: Exception) {
        }
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {
            }
        }
    }

    val chargeStatusText = when {
        isCharging && batteryPct >= maxCharge -> "وصل للحد الأقصى ($maxCharge%) - افصل الشحن"
        !isCharging && batteryPct <= minCharge -> "بطارية منخفضة ($minCharge%) - ابدأ الشحن"
        isCharging -> "جاري الشحن (الهدف: $maxCharge%)"
        else -> "وضع القيادة (النطاق: $minCharge% - $maxCharge%)"
    }
    val chargeStatusColor = when {
        isCharging && batteryPct >= maxCharge -> Color(0xFFFFB020)
        !isCharging && batteryPct <= minCharge -> Color(0xFFFF5A5F)
        isCharging -> Color(0xFF00C896)
        else -> Color(0xFF38BDF8)
    }

    if (isSleepMode) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable { isSleepMode = false },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(currentTime, color = Color(0xFF333333), fontSize = 64.sp, fontWeight = FontWeight.Light)
                Spacer(modifier = Modifier.height(12.dp))
                Text("وضع السكون (الكونتاكت مفصول) — المس الشاشة للتشغيل", color = Color(0xFF444444), fontSize = 16.sp)
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(currentTime, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text(currentDate, color = Color.LightGray, fontSize = 14.sp)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .background(chargeStatusColor.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = if (isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryStd,
                        contentDescription = null,
                        tint = chargeStatusColor,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("$batteryPct%", color = chargeStatusColor, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(chargeStatusText, color = Color.White, fontSize = 12.sp)
                    }
                }

                IconButton(
                    onClick = { showSettings = true },
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color(0xFF232E3E), RoundedCornerShape(12.dp))
                ) {
                    Icon(Icons.Default.Settings, contentDescription = "الإعدادات", tint = Color.White)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                BigDashTile(
                    title = "خرائط جوجل",
                    subtitle = "الملاحة والطريق",
                    icon = Icons.Default.Map,
                    accent = Color(0xFF00C896),
                    modifier = Modifier.weight(1f)
                ) {
                    openPackageOrFallback(context, "com.google.android.apps.maps")
                }

                BigDashTile(
                    title = "الصوتيات",
                    subtitle = "موسيقى وقرآن",
                    icon = Icons.Default.MusicNote,
                    accent = Color(0xFF38BDF8),
                    modifier = Modifier.weight(1f)
                ) {
                    val intent = Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_APP_MUSIC)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    try {
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        showAppDrawer = true
                    }
                }

                BigDashTile(
                    title = "التطبيقات",
                    subtitle = "كل تطبيقات الجهاز",
                    icon = Icons.Default.Apps,
                    accent = Color(0xFFA78BFA),
                    modifier = Modifier.weight(1f)
                ) {
                    showAppDrawer = true
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ControlButton(Icons.Default.VolumeDown, "خفض الصوت") {
                        try {
                            audioManager?.adjustStreamVolume(
                                AudioManager.STREAM_MUSIC,
                                AudioManager.ADJUST_LOWER,
                                AudioManager.FLAG_SHOW_UI
                            )
                        } catch (_: Exception) {
                        }
                    }
                    ControlButton(Icons.Default.VolumeUp, "رفع الصوت") {
                        try {
                            audioManager?.adjustStreamVolume(
                                AudioManager.STREAM_MUSIC,
                                AudioManager.ADJUST_RAISE,
                                AudioManager.FLAG_SHOW_UI
                            )
                        } catch (_: Exception) {
                        }
                    }
                }

                TextButton(onClick = { isSleepMode = true }) {
                    Icon(Icons.Default.Bedtime, contentDescription = null, tint = Color(0xFFFFB020))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("اختبار وضع السكون (ACC)", color = Color.White, fontSize = 14.sp)
                }
            }
        }
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = Color(0xFF151C26),
            title = { Text("إعدادات اللانشر والبطارية", color = Color.White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("بدء الشحن عند: $minCharge%", color = Color.White)
                    Slider(
                        value = minCharge.toFloat(),
                        onValueChange = {
                            minCharge = it.toInt()
                            prefs.edit().putInt("min_charge", minCharge).apply()
                        },
                        valueRange = 10f..50f
                    )

                    Text("فصل الشحن عند: $maxCharge%", color = Color.White)
                    Slider(
                        value = maxCharge.toFloat(),
                        onValueChange = {
                            maxCharge = it.toInt()
                            prefs.edit().putInt("max_charge", maxCharge).apply()
                        },
                        valueRange = 70f..100f
                    )

                    SettingSwitch("وضع السكون التلقائي عند فصل الشاحن (ACC)", autoSleepEnabled) {
                        autoSleepEnabled = it
                        prefs.edit().putBoolean("auto_sleep", it).apply()
                    }
                    SettingSwitch("إبقاء الشاشة مضاءة أثناء القيادة", keepScreenOn) {
                        keepScreenOn = it
                        prefs.edit().putBoolean("keep_screen_on", it).apply()
                    }
                    SettingSwitch("قفل الشاشة بـ DeviceAdmin عند فصل الكونتاكت", lockOnDisconnect) {
                        lockOnDisconnect = it
                        prefs.edit().putBoolean("lock_on_disconnect", it).apply()
                        if (it && dpm != null && !dpm.isAdminActive(adminComponent)) {
                            try {
                                val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                                    putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
                                    putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "لقفل الشاشة تلقائياً عند فصل الكونتاكت")
                                }
                                context.startActivity(intent)
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettings = false }) {
                    Text("إغلاق", color = Color(0xFF00C896))
                }
            }
        )
    }

    if (showAppDrawer) {
        val pm = context.packageManager
        val apps: List<ResolveInfo> = remember {
            try {
                val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
                pm.queryIntentActivities(intent, 0).sortedBy { it.loadLabel(pm).toString() }
            } catch (_: Exception) {
                emptyList()
            }
        }
        AlertDialog(
            onDismissRequest = { showAppDrawer = false },
            containerColor = Color(0xFF151C26),
            title = { Text("التطبيقات", color = Color.White) },
            text = {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(110.dp),
                    modifier = Modifier.height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(apps) { app ->
                        val label = app.loadLabel(pm).toString()
                        val pkg = app.activityInfo.packageName
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF232E3E)),
                            modifier = Modifier.clickable {
                                openPackageOrFallback(context, pkg)
                                showAppDrawer = false
                            }
                        ) {
                            Text(
                                text = label,
                                color = Color.White,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppDrawer = false }) {
                    Text("إغلاق", color = Color(0xFF00C896))
                }
            }
        )
    }
}

@Composable
fun BigDashTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF151C26)),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxHeight()
            .clickable { onClick() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(accent.copy(alpha = 0.15f), RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(40.dp))
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Color.LightGray, fontSize = 14.sp)
        }
    }
}

@Composable
fun ControlButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF232E3E)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Icon(icon, contentDescription = label, tint = Color.White)
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}

@Composable
fun SettingSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

fun openPackageOrFallback(context: Context, packageName: String) {
    try {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    } catch (_: Exception) {
    }
}
