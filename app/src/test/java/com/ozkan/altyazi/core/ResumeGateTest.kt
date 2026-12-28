package com.ozkan.altyazi.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResumeGateTest {

    private val gate = ResumeGate()

    private fun resumeOn(vararg frames: String) {
        gate.arm()
        frames.forEach(gate::observe)
    }

    @Test
    fun `speaks everything before the first resume`() {
        gate.observe("Where are you going?")
        assertTrue(gate.shouldSpeak("Where are you going?"))
    }

    @Test
    fun `does not speak the line on screen at resume`() {
        resumeOn("Where are you going?")
        assertFalse(gate.shouldSpeak("Where are you going?"))
    }

    @Test
    fun `stays armed while the same line is committed again`() {
        resumeOn("Where are you going?")
        gate.shouldSpeak("Where are you going?")
        assertFalse(gate.shouldSpeak("Where are you going?"))
    }

    @Test
    fun `speaks the next new line and then stops muting`() {
        resumeOn("Where are you going?")
        assertTrue(gate.shouldSpeak("To the old harbour."))
        assertTrue(gate.shouldSpeak("Where are you going?"))
    }

    @Test
    fun `only the first frame is the baseline`() {
        resumeOn("Where are you going?", "To the old harbour.")
        assertTrue(gate.shouldSpeak("To the old harbour."))
    }

    @Test
    fun `mutes nothing when the screen is blank at resume`() {
        resumeOn("", "Where are you going?")
        assertTrue(gate.shouldSpeak("Where are you going?"))
    }

    @Test
    fun `stops muting after five blank frames in a row`() {
        resumeOn("Where are you going?", "", "", "", "", "")
        assertTrue(gate.shouldSpeak("Where are you going?"))
    }

    @Test
    fun `stays muted through four blank frames`() {
        resumeOn("Where are you going?", "", "", "", "")
        assertFalse(gate.shouldSpeak("Where are you going?"))
    }

    @Test
    fun `a frame with text restarts the blank count`() {
        resumeOn("Where are you going?", "", "", "", "", "Where are you going?", "", "", "", "")
        assertFalse(gate.shouldSpeak("Where are you going?"))
    }

    @Test
    fun `a commit before any frame is spoken`() {
        gate.arm()
        assertTrue(gate.shouldSpeak("Where are you going?"))
    }

    @Test
    fun `arming again takes a new baseline`() {
        resumeOn("Where are you going?")
        resumeOn("To the old harbour.")
        assertFalse(gate.shouldSpeak("To the old harbour."))
    }

    @Test
    fun `a slightly misread long line stays muted`() {
        resumeOn("Where are you going?")
        assertFalse(gate.shouldSpeak("Where are you goinq?"))
    }

    @Test
    fun `a noisy read of 80 percent similarity stays muted`() {
        resumeOn("Where are you going?")
        assertFalse(gate.shouldSpeak("Where are you gxxxx?"))
    }

    @Test
    fun `a long line below 80 percent similarity is spoken`() {
        resumeOn("Where are you going?")
        assertTrue(gate.shouldSpeak("Where are you xxxxx?"))
    }

    @Test
    fun `short lines match exactly ignoring case and spacing`() {
        resumeOn("Come  on!")
        assertFalse(gate.shouldSpeak(" come on! "))
        assertTrue(gate.shouldSpeak("Come in!"))
    }

    @Test
    fun `a different number is a different line`() {
        resumeOn("You have 10 coins left")
        assertTrue(gate.shouldSpeak("You have 11 coins left"))
    }
}
