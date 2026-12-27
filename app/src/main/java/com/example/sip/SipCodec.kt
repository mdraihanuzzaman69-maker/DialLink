package com.example.sip

enum class SipCodec(
    val sdpName: String,
    val displayName: String,
    val payloadType: Int,
    val sampleRate: Int = 8000,
    val description: String
) {
    PCMU(
        sdpName = "PCMU",
        displayName = "G.711 µ-law (PCMU)",
        payloadType = 0,
        sampleRate = 8000,
        description = "Wide compatibility, crystal-clear voice (64 kbps)"
    ),
    PCMA(
        sdpName = "PCMA",
        displayName = "G.711 A-law (PCMA)",
        payloadType = 8,
        sampleRate = 8000,
        description = "Standard international G.711 voice (64 kbps)"
    );

    companion object {
        const val AUTO_CODE = "AUTO"

        fun fromCode(code: String): SipCodec {
            return when {
                code.equals("PCMA", ignoreCase = true) -> PCMA
                code.equals("PCMU", ignoreCase = true) -> PCMU
                else -> PCMA
            }
        }

        fun sdpOfferOrder(code: String): String {
            return when {
                code.equals("PCMU", ignoreCase = true) -> "0 8 101"
                else -> "8 0 101"
            }
        }

        fun sdpOfferOrderFrom(order: List<String>, fallback: SipCodec): String {
            val pts = order.mapNotNull {
                when {
                    it.equals("PCMU", ignoreCase = true) -> 0
                    it.equals("PCMA", ignoreCase = true) -> 8
                    else -> null
                }
            }.distinct().toMutableList()
            if (0 !in pts && 8 !in pts) {
                return sdpOfferOrder(fallback.sdpName)
            }
            if (0 !in pts) pts.add(0)
            if (8 !in pts) pts.add(8)
            pts.add(101)
            return pts.joinToString(" ")
        }

        fun formatLabel(code: String): String {
            return when {
                code.equals(AUTO_CODE, ignoreCase = true) || code.isBlank() -> "Auto"
                code.equals("PCMA", ignoreCase = true) -> "PCMA"
                code.equals("PCMU", ignoreCase = true) -> "PCMU"
                else -> code
            }
        }
    }
}

/**
 * Pure Kotlin ITU-T G.711 µ-law (PCMU) and A-law (PCMA) encoder/decoder for 8kHz mono PCM16.
 */
object G711Codec {
    private const val MULAW_BIAS = 0x84
    private const val MULAW_CLIP = 32635

    private val mulawExpLut = intArrayOf(
        0, 0, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 3, 3, 3, 3,
        4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4,
        5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5,
        5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, 5,
        6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6,
        6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6,
        6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6,
        6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6,
        7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7,
        7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7,
        7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7,
        7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7,
        7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7,
        7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7,
        7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7,
        7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7
    )

    private val alawDecodeTable = ShortArray(256) { i ->
        val a = i xor 0x55
        var t = (a and 0x0F) shl 4
        val seg = (a and 0x70) shr 4
        t = when (seg) {
            0 -> t + 8
            1 -> t + 0x108
            else -> (t + 0x108) shl (seg - 1)
        }
        (if ((a and 0x80) != 0) t else -t).toShort()
    }

    private val mulawDecodeTable = ShortArray(256) { i ->
        val u = i.inv() and 0xFF
        val sign = u and 0x80
        val exponent = (u shr 4) and 0x07
        val mantissa = u and 0x0F
        var sample = ((mantissa shl 3) + MULAW_BIAS) shl exponent
        sample -= MULAW_BIAS
        (if (sign != 0) -sample else sample).toShort()
    }

    fun encode(sample: Short, codec: SipCodec): Byte {
        return when (codec) {
            SipCodec.PCMU -> encodeMuLaw(sample)
            SipCodec.PCMA -> encodeALaw(sample)
        }
    }

    fun decode(encoded: Byte, codec: SipCodec): Short {
        val idx = encoded.toInt() and 0xFF
        return when (codec) {
            SipCodec.PCMU -> mulawDecodeTable[idx]
            SipCodec.PCMA -> alawDecodeTable[idx]
        }
    }

    private fun encodeMuLaw(sample: Short): Byte {
        var pcm = sample.toInt()
        val sign = if (pcm < 0) {
            pcm = -pcm
            0x80
        } else {
            0x00
        }
        if (pcm > MULAW_CLIP) pcm = MULAW_CLIP
        pcm += MULAW_BIAS
        val exponent = mulawExpLut[(pcm shr 7) and 0xFF]
        val mantissa = (pcm shr (exponent + 3)) and 0x0F
        return (sign or (exponent shl 4) or mantissa).inv().toByte()
    }

    private fun encodeALaw(sample: Short): Byte {
        var pcm = sample.toInt()
        val mask: Int
        if (pcm >= 0) {
            mask = 0xD5
        } else {
            mask = 0x55
            pcm = -pcm - 1
        }
        if (pcm > 32767) pcm = 32767
        val seg = when {
            pcm >= 0x4000 -> 7
            pcm >= 0x2000 -> 6
            pcm >= 0x1000 -> 5
            pcm >= 0x0800 -> 4
            pcm >= 0x0400 -> 3
            pcm >= 0x0200 -> 2
            pcm >= 0x0100 -> 1
            else -> 0
        }
        val aval = if (seg == 0) {
            (pcm shr 4) and 0x0F
        } else {
            (seg shl 4) or ((pcm shr (seg + 3)) and 0x0F)
        }
        return (aval xor mask).toByte()
    }
}
