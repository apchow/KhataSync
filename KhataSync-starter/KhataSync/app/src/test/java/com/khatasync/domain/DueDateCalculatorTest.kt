package com.khatasync.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DueDateCalculatorTest {

    private val delivery = LocalDate.parse("2026-10-22")

    @Test
    fun noWrittenAgreement_paysWithin15DaysOfDelivery() {
        val clock = DueDateCalculator.compute(deliveryDate = delivery)
        assertEquals(delivery, clock.acceptanceDate)
        assertEquals(LocalDate.parse("2026-11-06"), clock.payBy)
        assertEquals(LocalDate.parse("2026-11-07"), clock.appointedDay)
    }

    @Test
    fun writtenAgreement_usesAgreedDays() {
        val clock = DueDateCalculator.compute(deliveryDate = delivery, writtenCreditDays = 30)
        assertEquals(LocalDate.parse("2026-11-21"), clock.payBy)
    }

    @Test
    fun writtenAgreement_isCappedAt45Days() {
        val clock = DueDateCalculator.compute(deliveryDate = delivery, writtenCreditDays = 60)
        assertEquals(45L, clock.periodDays)
        assertEquals(LocalDate.parse("2026-12-06"), clock.payBy)
        assertTrue(clock.basis.contains("capped"))
    }

    @Test
    fun timelyObjection_movesAcceptanceToResolution() {
        val clock = DueDateCalculator.compute(
            deliveryDate = delivery,
            objectionRaised = LocalDate.parse("2026-10-25"),
            objectionResolved = LocalDate.parse("2026-10-30")
        )
        assertEquals(LocalDate.parse("2026-10-30"), clock.acceptanceDate)
        assertEquals(LocalDate.parse("2026-11-14"), clock.payBy)
    }

    @Test
    fun unresolvedObjection_pausesTheClock() {
        val clock = DueDateCalculator.compute(
            deliveryDate = delivery,
            objectionRaised = LocalDate.parse("2026-10-25")
        )
        assertTrue(clock.isPaused)
        assertNull(clock.payBy)
        assertNull(clock.appointedDay)
    }

    @Test
    fun lateObjection_doesNotMoveAcceptance() {
        val clock = DueDateCalculator.compute(
            deliveryDate = delivery,
            objectionRaised = LocalDate.parse("2026-11-10"), // 19 days after delivery
            objectionResolved = LocalDate.parse("2026-11-12")
        )
        assertEquals(delivery, clock.acceptanceDate)
        assertEquals(LocalDate.parse("2026-11-06"), clock.payBy)
    }

    @Test
    fun supplierOutsideTheAct_usesAgreedTermsUncapped() {
        val clock = DueDateCalculator.compute(deliveryDate = delivery, writtenCreditDays = 60, statuteApplies = false)
        assertEquals(LocalDate.parse("2026-12-21"), clock.payBy)
        assertNull(clock.appointedDay)
        assertTrue(!clock.statuteApplies)
    }
}
