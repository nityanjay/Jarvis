package com.nityanjay.jarvis

/** "Yuji" is not an English word, so match the sounds the recognizer knows. */
val WAKE_PHRASES = listOf("hey you ji", "hey yu ji", "hey you g")

fun isWakePhrase(json: String): Boolean = WAKE_PHRASES.any { it in json }
