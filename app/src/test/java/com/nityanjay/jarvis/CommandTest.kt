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

    @Test fun rejectsOtherText() {
        assertEquals(Command.Unknown, parse("delete all my files"))
        assertEquals(Command.Unknown, parse("forget 99999999999999999999"))
    }
}
