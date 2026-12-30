package dev.homecentre

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable

internal fun speechIntent(hint: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    putExtra(RecognizerIntent.EXTRA_PROMPT, hint)
    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
}

// The system recognizer owns the microphone. Return an editable draft, never auto-send.
@Composable internal fun VoiceInput(hint: String, enabled: Boolean, onText: (String) -> Unit) {
    val h = hub
    var owner by rememberSaveable { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val sameProfile = owner == h.member.id
        owner = null
        if (sameProfile && enabled && result.resultCode == Activity.RESULT_OK) {
            val words = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()?.trim()
            if (words.isNullOrEmpty()) h.tell("No speech detected. Try again or type your question.")
            else onText(words)
        }
    }
    IconButton({
        owner = h.member.id
        try {
            launcher.launch(speechIntent(hint))
        } catch (_: ActivityNotFoundException) {
            owner = null
            h.tell("No speech recognizer installed. Type your question instead.")
        } catch (_: SecurityException) {
            owner = null
            h.tell("Voice input is unavailable. Check the speech app’s microphone permission.")
        }
    }, enabled = enabled && owner == null) {
        Icon(icons.Mic, "Voice input")
    }
}
