package io.github.seanchangx.badgeek.protocol

import kotlin.random.Random

/** Encoding defaults that match what the badge has been fed in practice. */
object BadgePolicy {
    /** Delay before each packet of a file message. */
    const val FILE_PACKET_DELAY_MS: Long = 50

    /** MTU requested after connecting. */
    const val REQUESTED_MTU: Int = 512

    /** Name the badge advertises. */
    const val ADVERTISED_NAME: String = "E-Badge"

    const val NAME_LENGTH: Int = 15
    private const val NAME_ALPHABET = "ModuleSymbhasOwnPr-0123456789ABCDEFGHNRVfgctiUvz_KqYTJkLxpZXIjQW"

    /** JPEG quality for a static picture. */
    fun imageQuality(high: Boolean): Int = if (high) 96 else 93

    /** JPEG quality for animation frames; long animations trade quality for transfer time. */
    fun animationQuality(frameCount: Int, high: Boolean): Int = when {
        frameCount >= 10 -> if (high) 85 else 75
        else -> if (high) 93 else 90
    }

    /** A fresh badge name in the same alphabet and length the vendor app assigns. */
    fun isActivationName(name: String): Boolean = name.length == NAME_LENGTH && name.all { it in NAME_ALPHABET }

    fun randomName(random: Random = Random.Default): String =
        String(CharArray(NAME_LENGTH) { NAME_ALPHABET[random.nextInt(NAME_ALPHABET.length)] })

    /** Estimated transfer time for [messageBytes] at [mtu]. */
    fun estimatedMillis(messageBytes: Int, mtu: Int): Long {
        val payload = BadgeFraming.payloadSize(mtu)
        val packets = maxOf(1, (messageBytes + payload - 1) / payload)
        return packets * (FILE_PACKET_DELAY_MS + 8)
    }
}
