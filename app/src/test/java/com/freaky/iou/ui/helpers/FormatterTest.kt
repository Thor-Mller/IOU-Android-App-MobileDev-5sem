package com.freaky.iou.ui.helpers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FormatterTest {

    @Test
    fun `toKrString shows whole kroner without decimals`() {
        assertEquals("1 kr.", 100.toKrString())
    }

    @Test
    fun `toKrString pads oere to two digits`() {
        assertEquals("1.50 kr.", 150.toKrString())
    }

    @Test
    fun `toKrString keeps leading zero in oere`() {
        assertEquals("1.05 kr.", 105.toKrString())
    }

    @Test
    fun `toKrString formats zero`() {
        assertEquals("0 kr.", 0.toKrString())
    }

    @Test
    fun `toKrString omits suffix when showKr is false`() {
        assertEquals("1.50", 150.toKrString(showKr = false))
    }

    @Test
    fun `formatPercent shows whole percent without decimals`() {
        assertEquals("100%", formatPercent(10000))
    }

    @Test
    fun `formatPercent shows two decimals for fractions`() {
        assertEquals("33.33%", formatPercent(3333))
    }

    @Test
    fun `parseToCents converts whole kroner`() {
        assertEquals(1200, parseToCents("12"))
    }

    @Test
    fun `parseToCents accepts comma as decimal separator`() {
        assertEquals(1250, parseToCents("12,50"))
    }

    @Test
    fun `parseToCents trims whitespace`() {
        assertEquals(333, parseToCents(" 3.33 "))
    }

    @Test
    fun `parseToCents returns null for invalid input`() {
        assertNull(parseToCents("abc"))
    }
}
