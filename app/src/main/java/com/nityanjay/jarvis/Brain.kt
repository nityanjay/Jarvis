package com.nityanjay.jarvis

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig

/** On-device model. Call from one background thread only. */
class Brain(modelPath: String, cacheDir: String) {
    var usingGpu = true
        private set

    private val engine: Engine = try {
        start(modelPath, cacheDir, Backend.GPU())
    } catch (e: Exception) {
        usingGpu = false
        start(modelPath, cacheDir, Backend.CPU())
    }

    private fun start(model: String, cache: String, backend: Backend): Engine {
        val engine = Engine(EngineConfig(modelPath = model, backend = backend, cacheDir = cache))
        try {
            engine.initialize()
        } catch (e: Exception) {
            engine.close()
            throw e
        }
        return engine
    }

    fun ask(prompt: String): String =
        engine.createConversation(ConversationConfig(systemInstruction = Contents.of(SYSTEM))).use {
            it.sendMessage(prompt).toString().trim()
        }

    fun close() = engine.close()

    private companion object {
        const val SYSTEM = """You are Jarvis, a helpful assistant on an Android tablet.
If the user asks for one of these actions, reply with ONLY that line and nothing else:
open <app name>
open settings
remember <fact>
show memory
speak slower
speak faster
Otherwise answer briefly in plain text. You cannot do any other action, so never claim that you did."""
    }
}
