package com.ozkan.altyazi.obs

import java.util.Base64

/** Decodes the `imageData` of a screenshot: a base64 data URI, or bare base64. */
object ObsDataUri {

    private const val MARKER = ";base64,"

    fun decode(imageData: String?): ByteArray? {
        if (imageData == null) return null
        val payload = if (imageData.startsWith("data:")) {
            if (!imageData.startsWith("data:image/")) return null
            val marker = imageData.indexOf(MARKER)
            if (marker < 0) return null
            imageData.substring(marker + MARKER.length)
        } else {
            imageData
        }
        return try {
            Base64.getDecoder().decode(payload).takeIf { it.isNotEmpty() }
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}
