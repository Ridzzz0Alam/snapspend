package com.snapspend.core.balance

import kotlin.test.Test
import kotlin.test.assertEquals

private const val SKRILL = "skrill"
private const val WISE = "wise"
private const val REVOLUT = "revolut"
private const val ERSTE = ERSTE_ID

class CardOrderTest {
    private val cards = listOf(SKRILL, WISE, REVOLUT, ERSTE)

    @Test
    fun `without a saved order the default card is in front`() {
        assertEquals(listOf(SKRILL, WISE, REVOLUT, ERSTE), cardOrder(null, cards, ERSTE))
        assertEquals(listOf(SKRILL, REVOLUT, ERSTE, WISE), cardOrder("", cards, WISE))
    }

    @Test
    fun `the saved order wins over the default card`() {
        val order = listOf(ERSTE, SKRILL, WISE, REVOLUT)
        assertEquals(order, cardOrder(cardOrderText(order), cards, ERSTE))
    }

    @Test
    fun `a damaged saved order still has every card once`() {
        assertEquals(listOf(SKRILL, REVOLUT, WISE, ERSTE), cardOrder("wise,nope,wise,erste", cards, ERSTE))
    }

    @Test
    fun `rotating sends the front card to the back and four turns are a full round`() {
        val start = listOf(SKRILL, WISE, REVOLUT, ERSTE)
        assertEquals(listOf(ERSTE, SKRILL, WISE, REVOLUT), rotateCards(start))
        assertEquals(start, (1..4).fold(start) { order, _ -> rotateCards(order) })
    }

    @Test
    fun `a card can be moved to any place`() {
        val start = listOf(SKRILL, WISE, REVOLUT, ERSTE)
        assertEquals(listOf(WISE, REVOLUT, SKRILL, ERSTE), moveCard(start, SKRILL, 2))
        assertEquals(listOf(SKRILL, REVOLUT, ERSTE, WISE), moveCard(start, WISE, 4))
    }
}
