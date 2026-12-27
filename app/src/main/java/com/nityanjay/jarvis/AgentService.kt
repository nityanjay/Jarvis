package com.nityanjay.jarvis

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button

class Screen(val packageName: String, val nodes: List<AccessibilityNodeInfo>, val labels: List<String>) {
    fun describe(): String =
        "App: $packageName\n" + labels.indices.joinToString("\n") {
            "$it: ${labels[it]}" + if (nodes[it].isEditable) " (text box)" else ""
        }
}

/** Reads and controls the screen, only while a task the user approved is running. */
class AgentService : AccessibilityService() {
    private var stopButton: Button? = null

    override fun onServiceConnected() {
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        hideStop()
        instance = null
        return super.onUnbind(intent)
    }

    fun showStop(onStop: () -> Unit) {
        hideStop()
        val button = Button(this).apply {
            text = "STOP JARVIS"
            setOnClickListener { onStop() }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.END }
        getSystemService(WindowManager::class.java).addView(button, params)
        stopButton = button
    }

    fun hideStop() {
        stopButton?.let { getSystemService(WindowManager::class.java).removeView(it) }
        stopButton = null
    }

    fun read(): Screen? {
        val root = rootInActiveWindow ?: return null
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        val labels = mutableListOf<String>()
        fun visit(node: AccessibilityNodeInfo) {
            if (nodes.size >= 40) return
            if (node.isVisibleToUser && !node.isPassword &&
                (node.isClickable || node.isEditable)
            ) {
                val label = label(node, 0).take(60)
                if (label.isNotBlank() || node.isEditable) {
                    nodes.add(node)
                    labels.add(label)
                }
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
        }
        visit(root)
        return Screen(root.packageName?.toString().orEmpty(), nodes, labels)
    }

    private fun label(node: AccessibilityNodeInfo, depth: Int): String {
        val own = (node.text ?: node.contentDescription ?: node.hintText)?.toString()
        if (!own.isNullOrBlank()) return own.replace('\n', ' ')
        if (depth > 3) return ""
        return (0 until node.childCount)
            .mapNotNull { node.getChild(it) }
            .map { label(it, depth + 1) }
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }

    fun tap(node: AccessibilityNodeInfo) = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)

    /** Presses enter only in search boxes, so typing can never send a message. */
    fun type(node: AccessibilityNodeInfo, label: String, text: String): Boolean {
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val typed = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (typed && label.contains("search", ignoreCase = true) && Build.VERSION.SDK_INT >= 30) {
            node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return typed
    }

    fun scroll(down: Boolean): Boolean {
        val action = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        fun visit(node: AccessibilityNodeInfo): Boolean {
            if (node.isScrollable && node.performAction(action)) return true
            return (0 until node.childCount).any { i -> node.getChild(i)?.let(::visit) == true }
        }
        return rootInActiveWindow?.let(::visit) == true
    }

    fun back() = performGlobalAction(GLOBAL_ACTION_BACK)

    companion object {
        @Volatile
        var instance: AgentService? = null
    }
}
