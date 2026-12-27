package com.ozkan.altyazi.obs

import java.security.MessageDigest
import java.util.Base64

/** obs-websocket v5 password authentication. */
object ObsAuth {

    /** @return the answer to the server's [challenge]: base64(sha256(base64(sha256(password + salt)) + challenge)) */
    fun compute(password: String, salt: String, challenge: String): String = hash(hash(password + salt) + challenge)

    private fun hash(value: String): String =
        Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)))
}
