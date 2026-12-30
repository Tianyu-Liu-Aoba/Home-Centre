package dev.homecentre

import android.Manifest
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlin.math.abs

internal enum class FaceCheckMode(val label: String, val detail: String) {
    FAST("Fast", "Keeps the front camera open on the dashboard and the screen awake while plugged in."),
    BALANCED("Balanced", "Brief scans on light changes and about every 10 seconds in steady light."),
    LIGHT_ONLY("Light changes only", "Brief scans when lighting changes. People who cast no shadow may be missed.")
}

// A change in illuminance can bring the next scan forward. It never identifies a person.
internal class LightChange {
    private var baseline: Float? = null
    fun sample(lux: Float): Boolean {
        if (!lux.isFinite() || lux < 0) return false
        val previous = baseline ?: lux
        val changed = abs(previous - lux) >= maxOf(3f, previous * 0.18f)
        baseline = if (changed) lux else previous + (lux - previous) * 0.15f
        return changed
    }
}

private fun Hub.dashboardAvailable() = tab == Tab.HOME && sheet == null && !pluginDialog &&
    pairing == null && cookingCards == 0

internal fun Hub.acceptAutomaticFace(original: Member, result: FaceResult): Boolean {
    val person = (result as? FaceResult.Found)?.member ?: return false
    if (!dashboardAvailable() || asking || prompt.isNotBlank() || !storage.autoFaceSwitch || member != original ||
        SystemClock.elapsedRealtime() < facePauseUntil || person == original ||
        person !in profiles.members() || !storage.hasFace(person)) return false
    switchTo(person.id, automatic = true)
    tell("Switched to ${person.name}")
    return true
}

internal data class FaceStatus(val message: String, val processing: Boolean = false)

@Composable internal fun FaceDashboardSlot() {
    val h = hub
    DisposableEffect(h) {
        h.faceDashboardVisible = true
        onDispose { h.faceDashboardVisible = false }
    }
}

@Composable internal fun FaceCameraStatus() {
    val h = hub
    val status = h.faceStatus ?: return
    val wide = LocalConfiguration.current.screenWidthDp >= 920 || h.focusMode
    Row(Modifier.testTag("face-camera-status").background(ink.copy(.88f), CircleShape)
        .padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (status.processing) icons.Videocam else icons.VideocamOff,
            if (status.processing) "Face camera active" else "Face camera waiting",
            Modifier.size(18.dp), tint = if (status.processing) mint else frost)
        if (wide) Text(status.message, Modifier.padding(start = 6.dp).widthIn(max = 116.dp),
            color = frost, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun AutomaticFaceSwitch() {
    val h = hub
    if (!h.faceDashboardVisible || !h.dashboardAvailable() || !h.storage.autoFaceSwitch) return
    val window = LocalWindowInfo.current
    if (!window.isWindowFocused) return
    val owner = LocalLifecycleOwner.current
    val mode = h.storage.faceCheckMode
    if (mode == FaceCheckMode.FAST &&
        h.storage.context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
        DisposableEffect(h) {
            val power = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    h.faceKeepAwake = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                }
            }
            h.storage.context.registerReceiver(power, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            onDispose {
                h.storage.context.unregisterReceiver(power)
                h.faceKeepAwake = false
            }
        }
    }
    LaunchedEffect(owner, mode) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            withContext(Dispatchers.Main.immediate) {
                val context = h.storage.context
                if (h.profiles.members().none(h.storage::hasFace)) return@withContext
                if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    h.storage.autoFaceSwitch = false
                    h.tell("Automatic switching paused. Allow camera access in Face recognition.")
                    return@withContext
                }
                val lock = context.getSystemService(KeyguardManager::class.java)
                fun visible() = h.faceDashboardVisible && h.dashboardAvailable() && window.isWindowFocused &&
                    lock?.isKeyguardLocked != true && h.storage.autoFaceSwitch
                if (mode == FaceCheckMode.FAST) {
                    try {
                        while (isActive && visible()) {
                            h.faceStatus = FaceStatus("Starting camera")
                            scanFrontCamera(h, owner, continuousMatch = { match ->
                                if (visible()) {
                                    val switched = h.acceptAutomaticFace(h.member, match)
                                    val message = when {
                                        switched || match.member == h.member -> "Recognised"
                                        h.asking || h.prompt.isNotBlank() -> "Finish editing"
                                        else -> "Switching soon"
                                    }
                                    h.faceStatus = FaceStatus(message, true)
                                }
                            }) { message -> h.faceStatus = FaceStatus(message, true) }
                            ensureActive()
                            h.faceStatus = FaceStatus("Retrying camera")
                            delay(1_500)
                        }
                    } finally { h.faceStatus = null }
                    return@withContext
                }
                val sensors = context.getSystemService(SensorManager::class.java)
                val light = sensors?.getDefaultSensor(Sensor.TYPE_LIGHT)
                val changes = Channel<Unit>(Channel.CONFLATED)
                val listener = object : SensorEventListener {
                    val detector = LightChange()
                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                    override fun onSensorChanged(event: SensorEvent) {
                        if (detector.sample(event.values[0])) changes.trySend(Unit)
                    }
                }
                val listening = light != null &&
                    sensors.registerListener(listener, light, SensorManager.SENSOR_DELAY_NORMAL)
                if (mode == FaceCheckMode.LIGHT_ONLY && !listening) {
                    h.storage.autoFaceSwitch = false
                    h.tell("Light sensor unavailable. Select another mode in Face recognition.")
                    return@withContext
                }
                try {
                    if (mode == FaceCheckMode.LIGHT_ONLY) changes.receive() else delay(1_000)
                    while (isActive && visible()) {
                        // Wait through manual overrides and recent touches, even if another touch extends the pause.
                        val pause = h.facePauseUntil - SystemClock.elapsedRealtime()
                        if (pause > 0) {
                            delay(pause)
                            continue
                        }
                        val original = h.member
                        val result = scanFrontCamera(h, owner) { h.faceStatus = FaceStatus(it, true) }
                        h.faceStatus = null
                        ensureActive()
                        if (!visible()) break
                        h.acceptAutomaticFace(original, result)
                        // Ignore changes during capture. Limit repeated triggers in flickering light.
                        changes.tryReceive()
                        delay(3_000)
                        if (mode == FaceCheckMode.LIGHT_ONLY) changes.receive()
                        else withTimeoutOrNull(7_000) { changes.receive() }
                    }
                } finally {
                    h.faceStatus = null
                    if (listening) sensors?.unregisterListener(listener)
                    changes.close()
                }
            }
        }
    }
}
