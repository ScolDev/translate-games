package com.ozkan.altyazi.obs

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ObsSecretFormatTest {

    @Test
    fun `round trip`() {
        val iv = byteArrayOf(1, 2, 3)
        val encrypted = byteArrayOf(9, 8, 7, 6)
        val text = ObsSecretFormat.encode(iv, encrypted)
        assertEquals("v1:AQID:CQgHBg==", text)
        val sealed = ObsSecretFormat.decode(text)!!
        assertArrayEquals(iv, sealed.iv)
        assertArrayEquals(encrypted, sealed.encrypted)
    }

    @Test
    fun `garbage gives null`() {
        listOf(null, "", "plain", "v1:", "v1:AQID", "v2:AQID:CQgHBg==", "v1::CQgHBg==", "v1:AQID:", "v1:@@:CQgHBg==", "v1:AQID:CQgHBg==:x")
            .forEach { assertNull(it, ObsSecretFormat.decode(it)) }
    }
}
