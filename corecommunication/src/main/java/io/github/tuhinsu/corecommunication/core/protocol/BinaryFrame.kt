package io.github.tuhinsu.corecommunication.core.protocol

import io.github.tuhinsu.corecommunication.core.crypto.SessionCrypto
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer

enum class FrameType(val code: Byte) {
    HANDSHAKE(0x01),
    AUTHENTICATION(0x02),
    DATA(0x03),
    ACK(0x04),
    HEARTBEAT(0x05),
    IDENTITY_UPDATE(0x06),
    ROTATION_APPROVAL(0x07),
    ROTATION_REJECTION(0x08),
    DISCONNECT(0x09),
    ERROR(0x0A),
    PAIRING_REQUEST(0x0B),
    PAIRING_ACCEPT(0x0C),
    PAIRING_REJECT(0x0D),
    LAN_SHARE_CONTROL(0x0E),
    LAN_SHARE_DATA(0x0F);

    companion object {
        fun fromCode(code: Byte): FrameType =
            entries.firstOrNull { it.code == code }
                ?: throw IOException("Unknown frame type: $code")
    }
}

data class BinaryFrame(
    val version: Short = BinaryFrameCodec.PROTOCOL_VERSION,
    val type: FrameType,
    val sessionId: ByteArray,
    val sequenceNumber: Long,
    val payload: ByteArray
) {
    init {
        require(sessionId.size == 16) { "sessionId must be 16 bytes" }
    }
}

/**
 * Framed binary protocol over Tor TCP/UDS streams:
 * MAGIC (4B: "QRMS") | PROTOCOL_VERSION (2B) | MESSAGE_TYPE (1B) |
 * SESSION_ID (16B) | SEQUENCE_NUMBER (8B) | PAYLOAD_LENGTH (4B) |
 * PAYLOAD (N B) | AUTHENTICATION_TAG (16B, appended by ChaCha20-Poly1305 when encrypted)
 */
object BinaryFrameCodec {
    val MAGIC = byteArrayOf('Q'.code.toByte(), 'R'.code.toByte(), 'M'.code.toByte(), 'S'.code.toByte())
    const val PROTOCOL_VERSION: Short = 1
    const val HEADER_SIZE = 4 + 2 + 1 + 16 + 8 + 4 // 35 bytes
    const val MAX_PACKET_SIZE = 1024 * 1024 // 1 MiB

    fun encodeHeader(frame: BinaryFrame, wirePayloadLength: Int): ByteArray {
        val buf = ByteBuffer.allocate(HEADER_SIZE)
        buf.put(MAGIC)
        buf.putShort(frame.version)
        buf.put(frame.type.code)
        buf.put(frame.sessionId)
        buf.putLong(frame.sequenceNumber)
        buf.putInt(wirePayloadLength)
        return buf.array()
    }

    fun writeFrame(
        out: OutputStream,
        frame: BinaryFrame,
        txKey: ByteArray? = null
    ) {
        val wirePayload = if (txKey != null) {
            require(frame.payload.size <= MAX_PACKET_SIZE - 28) { "Frame exceeds MAX_PACKET_SIZE" }
            val aad = encodeHeader(frame, frame.payload.size + 28) // 12B nonce + 16B tag
            SessionCrypto.encryptFramePayload(txKey, frame.payload, aad)
        } else {
            require(frame.payload.size <= MAX_PACKET_SIZE) { "Frame exceeds MAX_PACKET_SIZE" }
            frame.payload
        }
        require(wirePayload.size <= MAX_PACKET_SIZE) { "Frame exceeds MAX_PACKET_SIZE" }
        val header = encodeHeader(frame, wirePayload.size)
        synchronized(out) {
            out.write(header)
            out.write(wirePayload)
            out.flush()
        }
    }

    fun readFrame(
        input: InputStream,
        rxKey: ByteArray? = null
    ): BinaryFrame {
        val dis = DataInputStream(input)
        val header = ByteArray(HEADER_SIZE)
        try {
            dis.readFully(header)
        } catch (e: EOFException) {
            throw e
        }
        val buf = ByteBuffer.wrap(header)
        val magic = ByteArray(4).also { buf.get(it) }
        if (!magic.contentEquals(MAGIC)) {
            throw IOException("Invalid frame magic")
        }
        val version = buf.short
        if (version != PROTOCOL_VERSION) {
            throw IOException("Unsupported protocol version: $version")
        }
        val type = FrameType.fromCode(buf.get())
        val sessionId = ByteArray(16).also { buf.get(it) }
        val seq = buf.long
        val length = buf.int
        if (length < 0 || length > MAX_PACKET_SIZE) {
            throw IOException("Invalid frame payload length: $length")
        }
        val wirePayload = ByteArray(length)
        dis.readFully(wirePayload)

        val plaintext = if (rxKey != null) {
            SessionCrypto.decryptFramePayload(rxKey, wirePayload, header)
        } else {
            wirePayload
        }

        return BinaryFrame(
            version = version,
            type = type,
            sessionId = sessionId,
            sequenceNumber = seq,
            payload = plaintext
        )
    }
}
