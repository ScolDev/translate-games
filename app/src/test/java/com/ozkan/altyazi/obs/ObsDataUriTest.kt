package com.ozkan.altyazi.obs

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ObsDataUriTest {

    private val bytes = "hello frame".toByteArray()
    private val base64 = "aGVsbG8gZnJhbWU="

    @Test
    fun `decodes a data uri`() {
        assertArrayEquals(bytes, ObsDataUri.decode("data:image/jpg;base64,$base64"))
        assertArrayEquals(bytes, ObsDataUri.decode("data:image/jpeg;base64,$base64"))
    }

    @Test
    fun `decodes raw base64`() {
        assertArrayEquals(bytes, ObsDataUri.decode(base64))
    }

    @Test
    fun `anything else gives null`() {
        listOf(null, "", "data:image/jpg;base64,", "data:image/jpg,$base64", "data:text/plain;base64,$base64", "@@@@", "a")
            .forEach { assertNull(it, ObsDataUri.decode(it)) }
    }
}
