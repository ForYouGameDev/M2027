package com.shadowarc.missu

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.core.content.ContextCompat
import com.shadowarc.missu.ui.MissuScreen

class MainActivity : ComponentActivity() {
    private val brain get() = (application as MissuApp).brain

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) brain.toggleListen() else brain.caption = "Microphone permission ke bina main sun nahi sakti. Type karke baat karo."
    }
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            var name = "model.gguf"
            contentResolver.query(uri, null, null, null, null)?.use { c -> val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (c.moveToFirst() && i >= 0) name = c.getString(i) }
            brain.importModel(uri, name)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                MissuScreen(
                    brain = brain,
                    onMic = {
                        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) brain.toggleListen()
                        else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onOpenA11y = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    onPickModel = { picker.launch(arrayOf("*/*")) },
                )
            }
        }
    }

    override fun onStart() { super.onStart(); brain.warmUp() }          // model (re)loads as soon as Missu is opened

    override fun onDestroy() {
        if (isFinishing) brain.onClose()                                 // close = stop voice + unload model from RAM
        super.onDestroy()
    }
}
