package com.personal.shelf

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.personal.shelf.ui.ShelfNavHost
import com.personal.shelf.ui.ShelfTheme

class MainActivity : ComponentActivity() {

    private var openItemId by mutableStateOf<String?>(null)
    private var sharedQuery by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)

        setContent {
            ShelfTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
                    LaunchedEffect(Unit) {
                        if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    ShelfNavHost(openItemId = openItemId, sharedQuery = sharedQuery)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_ITEM_ID)?.let { openItemId = it }
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            sharedQuery = sharedTextToQuery(
                text = intent.getStringExtra(Intent.EXTRA_TEXT),
                subject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
            )
        }
    }

    /** Shared links usually carry the page title as the subject; plain text is used as-is. */
    private fun sharedTextToQuery(text: String?, subject: String?): String? {
        val candidate = when {
            text.isNullOrBlank() -> subject
            text.contains("http://") || text.contains("https://") ->
                subject ?: text.substringBefore("http").trim().takeIf { it.isNotEmpty() }
            else -> text
        }
        return candidate
            ?.replace(Regex("\\s+"), " ")
            ?.substringBefore(" - ")
            ?.substringBefore(" | ")
            ?.trim()
            ?.take(80)
            ?.takeIf { it.isNotEmpty() }
    }

    companion object {
        const val EXTRA_ITEM_ID = "item_id"
    }
}
