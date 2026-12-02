package com.freaky.iou.ui.helpers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitTest {

    @Test
    fun `splitEquallyBps returns empty map for no members`() {
        assertTrue(splitEquallyBps(emptyList()).isEmpty())
    }

    @Test
    fun `splitEquallyBps gives a single member 100 percent`() {
        assertEquals(mapOf("a" to 10000), splitEquallyBps(listOf("a")))
    }

    @Test
    fun `splitEquallyBps gives leftover basis point to first member`() {
        assertEquals(
            mapOf("a" to 3334, "b" to 3333, "c" to 3333),
            splitEquallyBps(listOf("a", "b", "c"))
        )
    }

    @Test
    fun `splitEquallyBps always sums to 100 percent`() {
        for (size in 1..12) {
            val members = (1..size).map { "m$it" }
            assertEquals("size $size", 10000, splitEquallyBps(members).values.sum())
        }
    }

    @Test
    fun `calculateExactShares returns empty map for zero total`() {
        assertTrue(calculateExactShares(0, mapOf("a" to 10000)).isEmpty())
    }

    @Test
    fun `calculateExactShares returns empty map for no members`() {
        assertTrue(calculateExactShares(100, emptyMap()).isEmpty())
    }

    @Test
    fun `calculateExactShares leaves out members with zero percent`() {
        val shares = calculateExactShares(100, mapOf("a" to 10000, "b" to 0))
        assertFalse(shares.containsKey("b"))
        assertEquals(100, shares["a"])
    }

    @Test
    fun `calculateExactShares splits evenly when possible`() {
        assertEquals(
            mapOf("a" to 500, "b" to 500),
            calculateExactShares(1000, mapOf("a" to 5000, "b" to 5000))
        )
    }

    @Test
    fun `calculateExactShares gives leftover cent to largest remainder`() {
        // 100 cents at 3334/3333/3333 bps -> 33.34 / 33.33 / 33.33, so "a" gets the extra cent
        assertEquals(
            mapOf("a" to 34, "b" to 33, "c" to 33),
            calculateExactShares(100, mapOf("a" to 3334, "b" to 3333, "c" to 3333))
        )
    }

    @Test
    fun `calculateExactShares always sums to the total`() {
        val splits = listOf(
            splitEquallyBps(listOf("a", "b", "c")),
            splitEquallyBps((1..7).map { "m$it" }),
            mapOf("a" to 7000, "b" to 2000, "c" to 1000),
            mapOf("a" to 1, "b" to 9999),
        )
        val totals = listOf(1, 2, 99, 100, 101, 1001, 123_457)

        for (split in splits) for (total in totals) {
            assertEquals("total $total, split $split", total, calculateExactShares(total, split).values.sum())
        }
    }
}
