package com.freaky.iou.ui.payment.states

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class ExpenseStateTest {

    private fun state(total: Int, split: Map<String, Int>) =
        ExpenseState(
            title = "Test",
            totalAmount = total,
            groupId = UUID.randomUUID(),
            memberPercentages = split
        )

    @Test
    fun `isSplitValid is false when no members`() {
        assertFalse(state(100, emptyMap()).isSplitValid)
    }

    @Test
    fun `isSplitValid is true when split sums to 100 percent`() {
        assertTrue(state(100, mapOf("a" to 5000, "b" to 5000)).isSplitValid)
    }

    @Test
    fun `isSplitValid is false when split is under 100 percent`() {
        assertFalse(state(100, mapOf("a" to 5000, "b" to 4999)).isSplitValid)
    }

    @Test
    fun `isSplitValid is false when split is over 100 percent`() {
        assertFalse(state(100, mapOf("a" to 5000, "b" to 5001)).isSplitValid)
    }

    @Test
    fun `amountForMember returns 0 for unknown member`() {
        assertEquals(0, state(1000, mapOf("a" to 10000)).amountForMember("x"))
    }

    @Test
    fun `amountForMember returns share of total`() {
        assertEquals(500, state(1000, mapOf("a" to 5000, "b" to 5000)).amountForMember("a"))
    }

    @Test
    fun `getMembers returns everyone in the split`() {
        assertEquals(setOf("a", "b"), state(100, mapOf("a" to 5000, "b" to 5000)).getMembers())
    }
}
