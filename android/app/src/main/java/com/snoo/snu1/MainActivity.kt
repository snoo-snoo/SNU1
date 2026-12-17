package com.snoo.snu1

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.snoo.snu1.ui.Snu1Screen
import com.snoo.snu1.ui.Snu1ViewModel
import com.snoo.snu1.ui.theme.Snu1Theme

class MainActivity : ComponentActivity() {
    private val viewModel: Snu1ViewModel by viewModels()

    private val filePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.handleLocalFileUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            Snu1Theme {
                Snu1Screen(
                    viewModel = viewModel,
                    onPickFile = {
                        filePicker.launch(arrayOf("*/*"))
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                val sharedStream = extractStreamUri(intent)
                when {
                    !sharedText.isNullOrBlank() -> viewModel.importFromUrl(sharedText)
                    sharedStream != null -> viewModel.handleLocalFileUri(sharedStream)
                }
            }
            Intent.ACTION_VIEW -> {
                val data = intent.data
                if (data != null) {
                    if (data.scheme == "http" || data.scheme == "https") {
                        viewModel.importFromUrl(data.toString())
                    } else {
                        viewModel.handleLocalFileUri(data)
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun extractStreamUri(intent: Intent): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
    }
}
