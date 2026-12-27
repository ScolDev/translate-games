package com.ozkan.altyazi.obs

import org.junit.Assert.assertEquals
import org.junit.Test

class ObsAuthTest {

    private val salt = "lM1GncleQOaCu9lT1yeUZhFYnqhsLLP1G5lAGo3ixaI="
    private val challenge = "+IxH4CnCiqpX1rM9scsNynZzbOe4KhDeYcTNS3PDaeY="

    /** Expected value computed with openssl, outside the app. */
    @Test
    fun `answers the challenge as obs-websocket defines it`() {
        assertEquals("1Ct943GAT+6YQUUX47Ia/ncufilbe6+oD6lY+5kaCu4=", ObsAuth.compute("supersecretpassword", salt, challenge))
    }

    @Test
    fun `a different password gives a different answer`() {
        val other = ObsAuth.compute("another", salt, challenge)
        assertEquals(44, other.length)
        assertEquals(false, other == ObsAuth.compute("supersecretpassword", salt, challenge))
    }
}
