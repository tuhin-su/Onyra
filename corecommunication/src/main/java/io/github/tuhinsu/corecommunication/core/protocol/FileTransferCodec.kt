package io.github.tuhinsu.corecommunication.core.protocol

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Encodes and reassembles arbitrary binary / file-transfer payloads
 * into chunks that fit within BinaryFrameCodec.MAX_PACKET_SIZE.
 *
 * Wire format inside FrameType.DATA:
 * [TYPE_TAG (1B: 0x01=UTF8_TEXT, 0x02=BINARY_CHUNK)]
 * For BINARY_CHUNK:
 * [TRANSFER_ID (16B)] [CHUNK_INDEX (4B)] [TOTAL_CHUNKS (4B)] [NAME_LEN (2B)] [NAME_UTF8] [CHUNK_BYTES]
 */
object FileTransferCodec {
    const val TAG_TEXT: Byte = 0x01
    const val TAG_BINARY_CHUNK: Byte = 0x02
    const val DEFAULT_CHUNK_SIZE = 256 * 1024 // 256 KiB

    fun chunkBinary(
        transferId: ByteArray,
        fileName: String,
        data: ByteArray,
        chunkSize: Int = DEFAULT_CHUNK_SIZE
    ): List<ByteArray> {
        require(transferId.size == 16) { "transferId must be 16 bytes" }
        val nameBytes = fileName.toByteArray(Charsets.UTF_8)
        val totalChunks = ((data.size + chunkSize - 1) / chunkSize).coerceAtLeast(1)
        val chunks = ArrayList<ByteArray>(totalChunks)

        for (i in 0 until totalChunks) {
            val start = i * chunkSize
            val end = minOf(start + chunkSize, data.size)
            val sliceLen = end - start
            val buf = ByteBuffer.allocate(1 + 16 + 4 + 4 + 2 + nameBytes.size + sliceLen)
            buf.put(TAG_BINARY_CHUNK)
            buf.put(transferId)
            buf.putInt(i)
            buf.putInt(totalChunks)
            buf.putShort(nameBytes.size.toShort())
            buf.put(nameBytes)
            buf.put(data, start, sliceLen)
            chunks.add(buf.array())
        }
        return chunks
    }

    data class CompletedTransfer(
        val fileName: String,
        val data: ByteArray
    )

    class Reassembler {
        private val pending = ConcurrentHashMap<String, MutableMap<Int, ByteArray>>()

        fun acceptChunk(payload: ByteArray): CompletedTransfer? {
            if (payload.isEmpty() || payload[0] != TAG_BINARY_CHUNK) return null
            val buf = ByteBuffer.wrap(payload, 1, payload.size - 1)
            val idBytes = ByteArray(16).also { buf.get(it) }
            val index = buf.int
            val total = buf.int
            val nameLen = buf.short.toInt() and 0xFFFF
            val nameBytes = ByteArray(nameLen).also { buf.get(it) }
            val dataBytes = ByteArray(buf.remaining()).also { buf.get(it) }

            val key = idBytes.joinToString("") { "%02x".format(it) }
            val map = pending.getOrPut(key) { ConcurrentHashMap() }
            map[index] = dataBytes
            if (map.size < total) return null

            val out = ByteArrayOutputStream()
            for (i in 0 until total) {
                val part = map[i] ?: return null
                out.write(part)
            }
            pending.remove(key)
            return CompletedTransfer(String(nameBytes, Charsets.UTF_8), out.toByteArray())
        }
    }
}
