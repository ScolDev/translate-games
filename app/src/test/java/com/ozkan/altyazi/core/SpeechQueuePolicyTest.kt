package com.ozkan.altyazi.core

import com.ozkan.altyazi.core.SpeechQueuePolicy.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeechQueuePolicyTest {

    private val policy = SpeechQueuePolicy()

    private fun queue(text: String) = policy.next(text, queue = true)

    private fun flush(text: String, key: String = text) = policy.next(text, queue = false, key = key)

    private fun queued(text: String) = SpeechQueuePolicy.Utterance(text, Mode.ADD)

    private fun flushed(text: String) = SpeechQueuePolicy.Utterance(text, Mode.FLUSH)

    @Test
    fun `flush mode speaks a repeated text only once`() {
        assertEquals(flushed("Hello"), flush("Hello"))
        assertNull(flush("Hello"))
    }

    @Test
    fun `alternating lines are not repeated in either mode`() {
        for (queueMode in listOf(true, false)) {
            policy.reset()
            policy.next("The door is locked", queueMode)
            policy.next("Find the old key", queueMode)
            assertNull(policy.next("The door is locked", queueMode))
            assertNull(policy.next("Find the old key", queueMode))
        }
    }

    @Test
    fun `near-duplicate source is dropped even with a different translation`() {
        flush("Kapı kilitli", key = "The door is locked")
        assertNull(flush("Kapı kapalı", key = "The door is iocked"))
    }

    @Test
    fun `source comparison ignores case and whitespace`() {
        flush("Kapı kilitli", key = "The door is locked")
        flush("Anahtarı bul", key = "Find the old key")
        assertNull(flush("Kapı kapandı", key = "  THE door   is LOCKED "))
    }

    @Test
    fun `lines with different digits are never duplicates`() {
        queue("You need 100 gold")
        assertEquals(queued("You need 500 gold"), queue("You need 500 gold"))
    }

    @Test
    fun `similarity of exactly 90 percent is a duplicate`() {
        queue("abcdefghij klmnopqrs")
        assertNull(queue("abcdefghij klmnopqXY"))
    }

    @Test
    fun `similarity below 90 percent is spoken`() {
        queue("abcdefghij klmnopqrs")
        assertEquals(queued("abcdefghij klmnopXYZ"), queue("abcdefghij klmnopXYZ"))
    }

    @Test
    fun `a 12 character line is matched by similarity`() {
        queue("Open the box")
        assertNull(queue("Open the bex"))
    }

    @Test
    fun `an 11 character line is not matched by similarity`() {
        queue("Open a door")
        assertEquals(queued("Open a doar"), queue("Open a doar"))
    }

    @Test
    fun `short lines that alternate are spoken`() {
        queue("Yes.")
        queue("No.")
        assertEquals(queued("Yes."), queue("Yes."))
    }

    @Test
    fun `short exact repeat is skipped in flush mode`() {
        flush("Yes.")
        assertNull(flush(" yes. "))
    }

    @Test
    fun `a line that left the two-line window is spoken again`() {
        queue("The door is locked")
        queue("Find the old key")
        queue("Someone is coming")
        assertEquals(queued("The door is locked"), queue("The door is locked"))
    }

    @Test
    fun `dropped lines do not enter the window`() {
        queue("The door is locked")
        queue("Find the old key")
        assertNull(queue("The door is iocked"))
        queue("Someone is coming")
        // Had the dropped line entered, it would have pushed this one out.
        assertNull(queue("Find the old key"))
    }

    @Test
    fun `reset empties the whole window`() {
        queue("The door is locked")
        queue("Find the old key")
        policy.reset()
        assertEquals(queued("The door is locked"), queue("The door is locked"))
        assertEquals(queued("Find the old key"), queue("Find the old key"))
    }

    // ---------- Typewriter extension (detected on the source text) ----------

    @Test
    fun `queue mode speaks only the translated suffix when the translation extends too`() {
        policy.next("Merhaba", queue = true, key = "Hello")
        assertEquals(queued("dostum"), policy.next("Merhaba dostum", queue = true, key = "Hello friend"))
    }

    @Test
    fun `queue mode speaks the full translation when the translation does not extend`() {
        policy.next("Merhaba", queue = true, key = "Hello")
        assertEquals(queued("Selam dostum"), policy.next("Selam dostum", queue = true, key = "Hello friend"))
    }

    @Test
    fun `an unrelated source is spoken in full even if the translation extends`() {
        policy.next("Merhaba", queue = true, key = "Hello")
        assertEquals(queued("Merhaba dostum"), policy.next("Merhaba dostum", queue = true, key = "Good day friend"))
    }

    @Test
    fun `flush mode speaks the full text of an extension`() {
        flush("Open the door")
        assertEquals(flushed("Open the door now"), flush("Open the door now"))
    }

    @Test
    fun `a source extension with no new letter or digit is silent`() {
        flush("Kapıyı aç", key = "Open the door")
        assertNull(flush("Kapıyı açın!", key = "Open the door!"))
    }

    @Test
    fun `an extension is silent in queue mode when the translation did not grow`() {
        policy.next("Merhaba", queue = true, key = "Hello")
        assertNull(policy.next("Merhaba", queue = true, key = "Hello there"))
    }

    @Test
    fun `extension wins over similarity`() {
        queue("The old wooden door is locked")
        assertEquals(queued("up"), queue("The old wooden door is locked up"))
    }

    @Test
    fun `an extension replaces the newest entry instead of adding one`() {
        queue("Find the old key")
        queue("Hello")
        queue("Hello there friend")
        assertNull(queue("Find the old key"))
    }

    @Test
    fun `blank text is skipped and leaves the state unchanged`() {
        queue("Hello")
        assertNull(queue("   "))
        assertNull(policy.next("", queue = false))
        assertNull(queue("Hello"))
    }

    @Test
    fun `first line with empty state is enqueued`() {
        assertEquals(SpeechQueuePolicy.Utterance("Hello", Mode.ADD), queue("Hello"))
    }

    @Test
    fun `exact duplicate is skipped`() {
        queue("Hello there")
        assertNull(queue("Hello there"))
    }

    @Test
    fun `case-insensitive duplicate is skipped`() {
        queue("Hello there")
        assertNull(queue("hello THERE"))
    }

    @Test
    fun `whitespace-only difference is skipped`() {
        queue("Hello there")
        assertNull(queue("Hello there "))
        assertNull(queue("Hello there   "))
    }

    @Test
    fun `extension enqueues only the suffix and the state becomes the full text`() {
        queue("Hello")
        assertEquals(SpeechQueuePolicy.Utterance("there friend", Mode.ADD), queue("Hello there friend"))
        assertNull(queue("Hello there friend"))
    }

    @Test
    fun `extension with only whitespace is skipped`() {
        queue("Hello")
        assertNull(queue("Hello   "))
    }

    @Test
    fun `punctuation-only suffix is skipped`() {
        queue("Hello there")
        assertNull(queue("Hello there..."))
    }

    @Test
    fun `mid-word extension backs up to the start of the word`() {
        queue("Hello the")
        assertEquals(SpeechQueuePolicy.Utterance("there friend", Mode.ADD), queue("Hello there friend"))
    }

    @Test
    fun `shorter line is enqueued in full and becomes the state`() {
        queue("Hello there friend")
        assertEquals(SpeechQueuePolicy.Utterance("Hello there", Mode.ADD), queue("Hello there"))
        assertNull(queue("Hello there"))
    }

    @Test
    fun `unrelated line is enqueued in full`() {
        queue("Hello there")
        assertEquals(SpeechQueuePolicy.Utterance("Goodbye", Mode.ADD), queue("Goodbye"))
    }

    @Test
    fun `reset makes the same text enqueue in full again`() {
        queue("Hello")
        policy.reset()
        assertEquals(SpeechQueuePolicy.Utterance("Hello", Mode.ADD), queue("Hello"))
    }
}
