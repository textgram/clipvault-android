package com.clipvault.manager.service

import android.accessibilityservice.AccessibilityService
import android.content.ClipboardManager
import android.content.Context
import android.view.accessibility.AccessibilityEvent
import com.clipvault.manager.data.ClipDatabase
import com.clipvault.manager.data.ClipRepository
import kotlinx.coroutines.*

class ClipAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var repository: ClipRepository
    private var clipboardManager: ClipboardManager? = null
    private var lastCaptured: String = ""
    private var lastCaptureTime: Long = 0L
    private var listener: ClipboardManager.OnPrimaryClipChangedListener? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        val db = ClipDatabase.getInstance(this)
        repository = ClipRepository(db.clipDao())
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        listener = ClipboardManager.OnPrimaryClipChangedListener {
            serviceScope.launch { checkAndSave() }
        }
        clipboardManager?.addPrimaryClipChangedListener(listener!!)
        serviceScope.launch { checkAndSave() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type == AccessibilityEvent.TYPE_VIEW_CLICKED ||
            type == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED ||
            type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
            type == AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED
        ) {
            serviceScope.launch {
                delay(150)
                checkAndSave()
            }
        }
    }

    private suspend fun checkAndSave() {
        try {
            val clip = clipboardManager?.primaryClip ?: return
            if (clip.itemCount == 0) return
            val text = clip.getItemAt(0).coerceToText(this@ClipAccessibilityService).toString().trim()
            if (text.isBlank()) return
            if (text.length > 50000) return
            if (text == lastCaptured && System.currentTimeMillis() - lastCaptureTime < 800) return
            lastCaptured = text
            lastCaptureTime = System.currentTimeMillis()
            repository.insert(text)
        } catch (_: Exception) {}
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        try {
            listener?.let { clipboardManager?.removePrimaryClipChangedListener(it) }
        } catch (_: Exception) {}
        serviceScope.cancel()
        super.onDestroy()
    }
}
