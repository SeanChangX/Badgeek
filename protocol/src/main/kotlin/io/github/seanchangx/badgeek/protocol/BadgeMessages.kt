package io.github.seanchangx.badgeek.protocol

/** Message types (packet byte 1) understood by the badge. */
enum class BadgeCommand(val code: Int) {
    /** A single 360×360 picture in `IMB` format. Verified on hardware by the community spec. */
    StaticImage(6),

    /** A multi-frame animation in the frame-table format. */
    Animation(5),

    /** JSON control channel; also the type of the status the badge pushes. */
    Settings(13),
}

/** Builds the message bodies that are later split by [BadgeFraming]. */
object BadgeMessages {
    /**
     * The activation message the vendor app (Monokaro 3.2.6) sends, with command byte 13, when a
     * badge reports an empty `devname`. Byte for byte what the app builds: the inner object is
     * embedded **unescaped**, so the whole is not valid JSON (see docs/PROTOCOL.md):
     * `{"type":13,"filename":"{"type":13,"bglight":0,"breather":0,"devname":"NAME"}"}`.
     * The badge never shows this name; it only marks the badge as activated.
     */
    fun activation(devname: String): ByteArray {
        require(BadgePolicy.isActivationName(devname)) { "activation names come from BadgePolicy.randomName" }
        return "{\"type\":13,\"filename\":\"{\"type\":13,\"bglight\":0,\"breather\":0,\"devname\":\"$devname\"}\"}".encodeToByteArray()
    }

    /** `{"type":T,"data":` + raw file bytes + `}`. */
    fun file(command: BadgeCommand, bin: ByteArray): ByteArray {
        require(command != BadgeCommand.Settings) { "settings are not a file message" }
        val head = "{\"type\":${command.code},\"data\":".encodeToByteArray()
        val out = ByteArray(head.size + bin.size + 1)
        head.copyInto(out)
        bin.copyInto(out, head.size)
        out[out.size - 1] = '}'.code.toByte()
        return out
    }
}
