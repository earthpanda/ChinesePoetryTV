package com.chinesepoetry.tv.data

import com.chinesepoetry.tv.content.HomeCardAction
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupCompatibilityTest {
    @Test fun startupTextParsingDoesNotDependOnPlatformRegex() {
        // Host JVM regex tests can pass even when class initialization fails on Android.
        val classes = listOf(
            HomeCardAction::class.java,
            HomeCardAction.Companion::class.java,
            Class.forName("com.chinesepoetry.tv.data.PoetrySelectionKt"),
            Class.forName("com.chinesepoetry.tv.data.HanTextKt"),
        )
        for (type in classes) {
            val path = "/" + type.name.replace('.', '/') + ".class"
            val bytecode = requireNotNull(type.getResourceAsStream(path)).use { it.readBytes() }
            val constants = bytecode.toString(Charsets.ISO_8859_1)
            for (dependency in listOf("kotlin/text/Regex", "java/util/regex/Pattern")) {
                assertFalse("${type.name} references $dependency", dependency in constants)
            }
        }
    }

    @Test fun hanRangesIncludeSupplementaryCharactersAndExcludeGaps() {
        fun matches(codePoint: Int) = String(Character.toChars(codePoint)).hasExactlyHanCharacters(1)
        for (point in listOf(0x3007, 0x3400, 0x9FFF, 0xFA70, 0x20000, 0x2EBF0, 0x33479))
            assertTrue(matches(point))
        for (point in listOf(0x3002, 0x33FF, 0xA000, 0xFA6E, 0x2A6E0, 0x2EBE1, 0x3347A))
            assertFalse(matches(point))
    }
}
