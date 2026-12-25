package com.jin10telegraph

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.jin10telegraph.data.AppSettings
import com.jin10telegraph.data.FlashItem
import com.jin10telegraph.data.NewsBus
import com.jin10telegraph.data.SettingsStore
import com.jin10telegraph.notify.NotificationHelper
import com.jin10telegraph.service.NewsMonitorService
import com.jin10telegraph.ui.SettingsSheet
import com.jin10telegraph.ui.TelegraphScreen
import com.jin10telegraph.ui.theme.Jin10TelegraphTheme

class MainActivity : ComponentActivity() {
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        NewsBus.hydrateFromDisk(applicationContext)
        NotificationHelper.ensureChannels(this)
        requestNotificationPermissionIfNeeded()
        handleNotificationIntent(intent)

        val store = SettingsStore(applicationContext)

        setContent {
            val settings by store.settingsFlow.collectAsState(initial = AppSettings())
            var showSettings by remember { mutableStateOf(false) }

            LaunchedEffect(settings.pushEnabled) {
                if (settings.pushEnabled) {
                    NewsMonitorService.start(applicationContext)
                }
            }

            Jin10TelegraphTheme(themeMode = settings.themeMode) {
                TelegraphScreen(
                    settings = settings,
                    store = store,
                    onOpenSettings = { showSettings = true }
                )
                if (showSettings) {
                    SettingsSheet(
                        settings = settings,
                        store = store,
                        onDismiss = { showSettings = false }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        NewsBus.setAppInForeground(true)
    }

    override fun onPause() {
        NewsBus.setAppInForeground(false)
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        NewsBus.markTopAsRead(applicationContext)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        val flashId = intent?.getStringExtra(NotificationHelper.EXTRA_FLASH_ID) ?: return
        if (flashId.isBlank()) return

        val existing = NewsBus.findById(flashId)
        val item = existing ?: run {
            val title = intent.getStringExtra(NotificationHelper.EXTRA_FLASH_TITLE).orEmpty()
            val content = intent.getStringExtra(NotificationHelper.EXTRA_FLASH_CONTENT).orEmpty()
            val time = intent.getStringExtra(NotificationHelper.EXTRA_FLASH_TIME).orEmpty()
            val date = intent.getStringExtra(NotificationHelper.EXTRA_FLASH_DATE).orEmpty()
            val important = intent.getBooleanExtra(NotificationHelper.EXTRA_FLASH_IMPORTANT, false)
            val source = intent.getStringExtra(NotificationHelper.EXTRA_FLASH_SOURCE).orEmpty().ifBlank { "金十" }
            val url = intent.getStringExtra(NotificationHelper.EXTRA_FLASH_URL).orEmpty()
            FlashItem(
                id = flashId,
                rawTime = "$date $time".trim(),
                dateHeader = date,
                displayTime = time,
                title = title,
                content = content,
                isImportant = important,
                source = source,
                sourceUrl = url
            )
        }
        NewsBus.openFlashDetail(item)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
