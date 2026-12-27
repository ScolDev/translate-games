package com.ozkan.altyazi.obs

import java.util.Base64

/** Text form of an encrypted password: `v1:<base64 iv>:<base64 ciphertext>`. */
object ObsSecretFormat {

    private const val VERSION = "v1"

    class Sealed(val iv: ByteArray, val encrypted: ByteArray)

    fun encode(iv: ByteArray, encrypted: ByteArray): String {
        val base64 = Base64.getEncoder()
        return "$VERSION:${base64.encodeToString(iv)}:${base64.encodeToString(encrypted)}"
    }

    /** @return null for anything that is not a well-formed value */
    fun decode(text: String?): Sealed? {
        val parts = text?.split(':') ?: return null
        if (parts.size != 3 || parts[0] != VERSION) return null
        return try {
            val iv = Base64.getDecoder().decode(parts[1])
            val encrypted = Base64.getDecoder().decode(parts[2])
            if (iv.isEmpty() || encrypted.isEmpty()) null else Sealed(iv, encrypted)
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}
