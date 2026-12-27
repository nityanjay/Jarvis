package com.nityanjay.jarvis

/** Structured commands. Only these can ever be executed. */
sealed interface Command {
    data class OpenApp(val name: String) : Command
    data object OpenSettings : Command
    data class Remember(val fact: String) : Command
    data object ShowMemory : Command
    data class Forget(val id: Long) : Command
    data class ChangeSpeed(val step: Float) : Command
    data class Search(val where: String, val query: String) : Command
    data class Task(val goal: String) : Command
    data class Call(val name: String) : Command
    data object Unknown : Command
}

/** Actions the model may request. Deleting memory is left to the user. */
fun fromModel(reply: String): Command {
    val line = reply.trim().trim('`', '"')
    if ('\n' in line) return Command.Unknown
    return parse(line).takeUnless { it is Command.Forget } ?: Command.Unknown
}

/** Stops the model from opening Settings when the user never mentioned them. */
fun allowed(command: Command, userText: String): Boolean =
    command != Command.OpenSettings || userText.contains("setting", ignoreCase = true)

fun parse(input: String): Command {
    val text = input.trim().trimEnd('.', '!', '?')
    val lower = text.lowercase()
    Regex("^forget\\s+#?(\\d+)$").find(lower)?.let {
        val id = it.groupValues[1].toLongOrNull() ?: return Command.Unknown
        return Command.Forget(id)
    }
    val places = "youtube|play store|google|chrome|maps"
    Regex("^(?:open )?($places)(?: and| then)? search(?: for)? (.+)$", RegexOption.IGNORE_CASE)
        .find(text)?.let { return Command.Search(it.groupValues[1].lowercase(), it.groupValues[2]) }
    Regex("^search(?: for)? (.+) (?:on|in) ($places)$", RegexOption.IGNORE_CASE)
        .find(text)?.let { return Command.Search(it.groupValues[2].lowercase(), it.groupValues[1]) }
    return when {
        lower.startsWith("call ") -> Command.Call(text.substring(5).trim())
        lower.startsWith("do ") -> Command.Task(text.substring(3).trim())
        lower.startsWith("task ") -> Command.Task(text.substring(5).trim())
        lower.startsWith("open ") && (" and " in lower || " then " in lower) -> Command.Task(text)
        lower == "speak slower" -> Command.ChangeSpeed(-0.1f)
        lower == "speak faster" -> Command.ChangeSpeed(0.1f)
        lower == "open settings" -> Command.OpenSettings
        lower.startsWith("open ") -> Command.OpenApp(text.substring(5).trim())
        lower.startsWith("remember ") -> Command.Remember(text.substring(9).trim())
        lower == "show memory" || lower == "what do you remember" -> Command.ShowMemory
        else -> Command.Unknown
    }
}
