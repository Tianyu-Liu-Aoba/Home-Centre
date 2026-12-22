package dev.homecentre

import android.nfc.NfcAdapter
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.tech.Ndef
import androidx.compose.material3.*
import androidx.compose.runtime.*
import java.util.concurrent.atomic.AtomicBoolean

@Composable fun TagWriter(url: String) {
    val ctx = activity
    val h = hub
    val adapter = remember { NfcAdapter.getDefaultAdapter(ctx) } ?: return
    var armed by remember { mutableStateOf(false) }
    Text("On an NFC tablet, write this temporary session to a blank NDEF tag. The link expires with the session.")
    OutlinedButton({ armed = !armed }) { Text(if (armed) "Cancel tag writing" else "Write blank NFC tag") }
    if (!armed) return
    Text("Hold a blank tag against the tablet.")
    DisposableEffect(url) {
        val waiting = AtomicBoolean(true)
        val callback = NfcAdapter.ReaderCallback { tag ->
            if (!waiting.compareAndSet(true, false)) return@ReaderCallback
            val result = runCatching {
                requireNotNull(Ndef.get(tag)).use { ndef ->
                    ndef.connect()
                    val old = ndef.ndefMessage
                    require(old == null || old.records.all { it.tnf == NdefRecord.TNF_EMPTY })
                    val message = NdefMessage(NdefRecord.createUri(url))
                    require(ndef.isWritable && ndef.maxSize >= message.toByteArray().size)
                    ndef.writeNdefMessage(message)
                }
            }
            ctx.runOnUiThread {
                armed = false
                h.tell(if (result.isSuccess) "Tag ready for this session." else "Use an empty, writable NDEF tag.")
            }
        }
        val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V
        runCatching { adapter.enableReaderMode(ctx, callback, flags, null) }
            .onFailure { armed = false; h.tell("Check NFC settings.") }
        onDispose {
            waiting.set(false)
            runCatching { adapter.disableReaderMode(ctx) }
        }
    }
}
