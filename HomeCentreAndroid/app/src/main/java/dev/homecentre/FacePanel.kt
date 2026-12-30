package dev.homecentre

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay

private enum class ScanMode { ENROL, SWITCH, AUTOMATIC }

@Composable
internal fun FacePanel(back: () -> Unit) {
    val h = hub
    val ctx = activity
    val member = h.member
    val store = h.storage
    var mode by remember { mutableStateOf<ScanMode?>(null) }
    var pending by remember { mutableStateOf<ScanMode?>(null) }
    var denied by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<FaceResult?>(null) }
    var captured by remember { mutableLongStateOf(0L) }
    var removing by remember { mutableStateOf(false) }
    var automatic by remember { mutableStateOf(store.autoFaceSwitch) }
    var checkMode by remember { mutableStateOf(store.faceCheckMode) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        denied = !allowed
        if (allowed && pending == ScanMode.AUTOMATIC) {
            store.autoFaceSwitch = true
            automatic = true
        } else if (allowed) mode = pending
        pending = null
    }
    fun start(action: ScanMode) {
        result = null
        denied = false
        pending = action
        permission.launch(Manifest.permission.CAMERA)
    }
    fun cancel() {
        mode = null
        result = null
        removing = false
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { cancel() }

    val current = result
    val action = mode
    when {
        action != null -> {
            Text(if (action == ScanMode.ENROL) "Set up a face for ${member.name}" else "Switch by face")
            FaceCamera(if (action == ScanMode.ENROL) member else null) {
                captured = SystemClock.elapsedRealtime()
                result = it
                mode = null
            }
            TextButton(::cancel) { Text("Cancel scan") }
        }
        current is FaceResult.Found -> {
            val person = current.member
            val match = LocalMatch(person.id, captured)
            fun valid() = candidate(listOf(match), SystemClock.elapsedRealtime(), h.profiles.members(), h.member.id) == person &&
                store.hasFace(person)
            if (person == member) {
                Text("You’re already using ${member.name}.")
            } else {
                LaunchedEffect(match) {
                    delay(10_000)
                    result = FaceResult.Stop("Match expired. Scan again to switch.")
                }
                Text("Switch to ${person.name}?", style = MaterialTheme.typography.titleLarge)
                Button({
                    if (valid()) h.switchTo(person.id)
                    else result = FaceResult.Stop("Match expired. Scan again to switch.")
                }) { Text("Switch") }
            }
            TextButton(::cancel) { Text("Stay here") }
        }
        current is FaceResult.Enrol -> {
            Text("Save this face for ${member.name}?", style = MaterialTheme.typography.titleLarge)
            Text("Only an encrypted face template is saved on this tablet. You can remove it here.")
            Button({
                runCatching { store.saveFace(member, current.vector) }
                    .onSuccess { h.tell("Face saved for ${member.name}"); back() }
                    .onFailure { result = FaceResult.Stop("Couldn’t save the face on this tablet.") }
            }) { Text("Save face") }
            TextButton(::cancel) { Text("Cancel") }
        }
        removing -> {
            Text("Remove the saved face for ${member.name}? You can still choose this profile manually.")
            Button({
                store.forgetFace(member)
                automatic = store.autoFaceSwitch
                checkMode = store.faceCheckMode
                cancel()
            }) { Text("Remove face") }
            TextButton(::cancel) { Text("Cancel") }
        }
        else -> {
            val enrolled = h.profiles.members().filter(store::hasFace)
            Text("Face recognition", style = MaterialTheme.typography.titleLarge)
            Text("Face matching runs on this tablet. No photos are saved. Anyone can still switch manually.")
            val front = ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)
            if (automatic || (enrolled.isNotEmpty() && front)) {
                Row(Modifier.fillMaxWidth().toggleable(automatic, enabled = pending == null, role = Role.Switch) { enabled ->
                        if (enabled) start(ScanMode.AUTOMATIC)
                        else {
                            store.autoFaceSwitch = false
                            automatic = false
                        }
                    }, verticalAlignment = Alignment.CenterVertically) {
                    Text("Switch automatically", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Switch(checked = automatic, enabled = pending == null, onCheckedChange = null)
                }
                Text("On the dashboard, the front camera can switch to any saved face without asking. A photo could also match.",
                    style = MaterialTheme.typography.bodySmall)
                if (automatic) {
                    Column(Modifier.selectableGroup()) {
                        FaceCheckMode.entries.forEach { choice ->
                            if (choice == FaceCheckMode.LIGHT_ONLY &&
                                !ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_LIGHT)) return@forEach
                            Row(Modifier.fillMaxWidth().selectable(checkMode == choice, role = Role.RadioButton) {
                                checkMode = choice
                                store.faceCheckMode = choice
                            }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = checkMode == choice, onClick = null)
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(choice.label)
                                    Text(choice.detail, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                } else Text("${checkMode.label} · ${checkMode.detail}", style = MaterialTheme.typography.bodySmall)
            }
            if (current is FaceResult.Stop) Text(current.message, color = colors.error)
            if (denied) {
                Text("Allow camera access to scan a face.", color = colors.error)
                TextButton({
                    ctx.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                }) { Text("Open app settings") }
            }
            if (h.pairing != null) {
                Text("Stop phone sharing before scanning a face.")
            } else if (!front) {
                Text("This device has no front camera. Choose a profile manually.")
            } else {
                if (enrolled.isNotEmpty()) {
                    Button({ start(ScanMode.SWITCH) }, enabled = pending == null) {
                        Icon(icons.Face, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Switch by face")
                    }
                }
                if (member !in enrolled) {
                    FilledTonalButton({ start(ScanMode.ENROL) }, enabled = pending == null) {
                        Text("Set up face for ${member.name}")
                    }
                }
            }
            if (member in enrolled) {
                TextButton({ removing = true }) { Text("Remove face for ${member.name}", color = colors.error) }
            }
            TextButton(back) { Text("Back to profiles") }
        }
    }
}
