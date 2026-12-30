package dev.homecentre

import android.os.SystemClock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch

enum class Modality { FACE, VOICE }

// Adapters own local capture, inference, enrolment and deletion. Emit only
// accepted matches for enrolled profiles. Null means unknown or ambiguous.
data class LocalMatch(val memberId: String, val elapsedMillis: Long)
interface RecognitionPort {
    val modality: Modality
    fun matches(): Flow<LocalMatch?>
    fun forget(memberId: String)
}

class RecognitionPorts(val face: RecognitionPort? = null, val voice: RecognitionPort? = null) {
    init {
        require(face == null || face.modality == Modality.FACE)
        require(voice == null || voice.modality == Modality.VOICE)
    }
    val adapters = listOfNotNull(face, voice)
    fun forget(id: String) = adapters.forEach { it.forget(id) }
}

fun candidate(matches: Collection<LocalMatch>, now: Long, members: List<Member>, active: String): Member? {
    val ids = matches.filter { now - it.elapsedMillis in 0..10000 }.map { it.memberId }.distinct()
    val id = ids.singleOrNull() ?: return null
    return members.firstOrNull { it.id == id && it.id != active }
}

@Composable fun RecognitionPrompt(ports: RecognitionPorts) {
    if (ports.adapters.isEmpty()) return
    val h = hub
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val seen = remember { mutableStateMapOf<Modality,LocalMatch>() }
    val enabled = h.tab == Tab.HOME && h.sheet == null && h.pairing == null
    LaunchedEffect(ports, h.member, enabled, lifecycle) {
        seen.clear()
        if (!enabled) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                coroutineScope {
                    ports.adapters.forEach { adapter ->
                        launch {
                            adapter.matches().catch { emit(null) }.collect { match ->
                                if (match == null) seen.remove(adapter.modality)
                                else seen[adapter.modality] = match
                            }
                        }
                    }
                    while (isActive) {
                        delay(500)
                        val now = SystemClock.elapsedRealtime()
                        seen.entries.filter { now - it.value.elapsedMillis !in 0..10000 }
                            .forEach { seen.remove(it.key) }
                    }
                }
            } finally { seen.clear() }
        }
    }
    if (!enabled || seen.isEmpty()) return
    fun proposal() = candidate(seen.values, SystemClock.elapsedRealtime(), h.profiles.members(), h.member.id)
    val person = proposal() ?: return
    AlertDialog(onDismissRequest = { seen.clear() },title = { Text("Switch to ${person.name}?") },
        text = { Text("A local recognition provider suggested this profile.") },
        confirmButton = {
            Button({
                if (proposal() == person) h.switchTo(person.id)
                seen.clear()
            }) { Text("Switch") }
        },dismissButton = { TextButton({ seen.clear() }) { Text("Stay here") } })
}
