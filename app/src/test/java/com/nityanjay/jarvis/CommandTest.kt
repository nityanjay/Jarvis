package com.nityanjay.jarvis

import org.junit.Assert.assertEquals
import org.junit.Test

class CommandTest {
    @Test fun parsesCommands() {
        assertEquals(Command.OpenApp("YouTube"), parse("Open YouTube."))
        assertEquals(Command.ChangeSpeed(-0.1f), parse("Speak slower."))
        assertEquals(Command.OpenSettings, parse("open settings"))
        assertEquals(Command.Remember("I like tea"), parse("remember I like tea"))
        assertEquals(Command.ShowMemory, parse("What do you remember?"))
        assertEquals(Command.Forget(3), parse("forget #3"))
    }

    @Test fun limitsModelActions() {
        assertEquals(Command.OpenApp("Chrome"), fromModel("open Chrome"))
        assertEquals(Command.Unknown, fromModel("forget 1"))
        assertEquals(Command.Unknown, fromModel("open Chrome\nand more"))
    }

    @Test fun parsesSearchAndTasks() {
        assertEquals(Command.Search("youtube", "minecraft"), parse("Open YouTube and search Minecraft".replace("Minecraft", "minecraft")))
        assertEquals(Command.Search("youtube", "minecraft"), parse("search for minecraft on youtube"))
        assertEquals(Command.Task("open clock and start a timer"), parse("open clock and start a timer"))
    }

    @Test fun guardsAgentSteps() {
        assertEquals(Step.Tap(4), parseStep("tap 4"))
        assertEquals(Step.Type(2, "Minecraft"), parseStep("type 2 Minecraft"))
        assertEquals(null, parseStep("I will tap the button"))
        assertEquals(true, isRisky("Send message"))
        assertEquals(false, isRisky("Search"))
        assertEquals(true, isBlockedApp("com.phonepe.app"))
        assertEquals(false, isBlockedApp("com.google.android.youtube"))
    }

    @Test fun callsAndSettingsGuard() {
        assertEquals(Command.Call("mom"), parse("Call mom."))
        assertEquals(false, allowed(Command.OpenSettings, "ring my mother"))
        assertEquals(true, allowed(Command.OpenSettings, "show me settings"))
    }

    @Test fun detectsWakePhrase() {
        assertEquals(true, isWakePhrase("{\"partial\" : \"hey you ji\"}"))
        assertEquals(false, isWakePhrase("{\"partial\" : \"hey you\"}"))
    }

    @Test fun rejectsOtherText() {
        assertEquals(Command.Unknown, parse("delete all my files"))
        assertEquals(Command.Unknown, parse("forget 99999999999999999999"))
    }
}
