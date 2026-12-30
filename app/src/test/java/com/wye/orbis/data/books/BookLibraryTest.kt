package com.wye.orbis.data.books

import org.junit.Assert.*
import org.junit.Test

class BookLibraryTest {
    @Test fun chaptersAndEncoding() {
        val text = "第一章 早晨\r\n开始。\r\n第二章 黄昏\r\n结束。"
        for (enc in listOf(Charsets.UTF_8, Charsets.UTF_16, charset("GB18030"))) {
            val chapters = mutableListOf<String>()
            splitText(decodeText(text.toByteArray(enc)), "正文") { label, _ -> chapters.add(label) }
            assertEquals(listOf("第一章 早晨", "第二章 黄昏"), chapters)
        }
    }

    @Test fun longLineDoesNotSplitSurrogates() {
        val input = "读".repeat(11999) + "📖" + "书".repeat(12500)
        val output = mutableListOf<String>()
        splitText(input, "正文") { _, body -> output.add(body) }
        assertEquals(3, output.size)
        assertTrue(output.all { it.length <= 12000 && !it.last().isHighSurrogate() })
        assertEquals(input, output.joinToString(""))
    }
}
