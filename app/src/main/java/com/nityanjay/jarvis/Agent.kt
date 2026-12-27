package com.nityanjay.jarvis

/** One step of the screen agent. Anything else the model says is rejected. */
sealed interface Step {
    data class Open(val app: String) : Step
    data class Tap(val index: Int) : Step
    data class Type(val index: Int, val text: String) : Step
    data class Scroll(val down: Boolean) : Step
    data object Back : Step
    data object Done : Step
}

fun parseStep(reply: String): Step? {
    val line = reply.trim().lineSequence().firstOrNull()?.trim()?.trim('`', '"') ?: return null
    val lower = line.lowercase()
    Regex("^tap (\\d{1,3})$").find(lower)?.let { return Step.Tap(it.groupValues[1].toInt()) }
    Regex("^type (\\d{1,3}) (.+)$", RegexOption.IGNORE_CASE).find(line)
        ?.let { return Step.Type(it.groupValues[1].toInt(), it.groupValues[2]) }
    return when {
        lower.startsWith("open ") -> Step.Open(line.substring(5).trim())
        lower == "scroll down" -> Step.Scroll(true)
        lower == "scroll up" -> Step.Scroll(false)
        lower == "back" -> Step.Back
        lower == "done" -> Step.Done
        else -> null
    }
}

/** Buttons the agent must leave for the user to press. */
fun isRisky(label: String): Boolean =
    Regex("\\b(send|pay|buy|purchase|order|checkout|delete|remove|erase|reset|uninstall|install|subscribe|post|share|confirm|allow|grant|transfer|call)\\b",
        RegexOption.IGNORE_CASE).containsMatchIn(label)

/** Apps the agent never reads or controls. */
fun isBlockedApp(packageName: String): Boolean =
    listOf("bank", "pay", "wallet", "upi", "paisa", "phonepe", "bhim", "settings", "packageinstaller",
        "permissioncontroller", "securitycenter", "securitycore").any { it in packageName.lowercase() }
