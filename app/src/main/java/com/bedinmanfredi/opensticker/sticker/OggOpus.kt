package com.bedinmanfredi.opensticker.sticker

import java.io.ByteArrayOutputStream

/**
 * Wraps raw Opus packets into an Ogg file (the ".opus" format WhatsApp asks for sticker sounds).
 * Written by hand so page positions never have gaps, which WhatsApp checks.
 */
object OggOpus {

    private const val SERIAL = 0x4F535431
    private const val MAX_SEGMENTS = 255

    /** Audio packets put on one page: about one second, so players can seek. */
    private const val PACKETS_PER_PAGE = 50

    private const val FLAG_FIRST = 0x02
    private const val FLAG_LAST = 0x04

    private val CRC_TABLE = IntArray(256) { index ->
        var value = index shl 24
        repeat(8) { value = if (value and 0x80000000.toInt() != 0) (value shl 1) xor 0x04C11DB7 else value shl 1 }
        value
    }

    /**
     * @param packets Opus packets in order, as the encoder gave them
     * @param preSkip samples (at 48 kHz) the decoder throws away at the start
     * @param inputRate sample rate of the sound before encoding
     * @param playableSamples length of the sound at 48 kHz, or -1 to keep everything in the packets
     */
    fun write(packets: List<ByteArray>, channels: Int, preSkip: Int, inputRate: Int, playableSamples: Long): ByteArray {
        val out = ByteArrayOutputStream()
        var sequence = 0
        out.write(page(listOf(head(channels, preSkip, inputRate)), 0L, FLAG_FIRST, sequence++))
        out.write(page(listOf(tags()), 0L, 0, sequence++))

        val total = packets.sumOf { packetSamples(it).toLong() }
        val end = if (playableSamples >= 0) minOf(total, preSkip + playableSamples) else total
        var position = 0L
        var index = 0
        while (index < packets.size) {
            val onPage = ArrayList<ByteArray>()
            var segments = 0
            while (index < packets.size && onPage.size < PACKETS_PER_PAGE) {
                val needed = packets[index].size / 255 + 1
                if (segments + needed > MAX_SEGMENTS) break
                segments += needed
                position += packetSamples(packets[index])
                onPage += packets[index]
                index++
            }
            // A single packet too big for a page cannot come out of a 32 kbps encoder.
            if (onPage.isEmpty()) break
            val last = index >= packets.size
            out.write(page(onPage, if (last) end else position, if (last) FLAG_LAST else 0, sequence++))
        }
        return out.toByteArray()
    }

    /** Samples at 48 kHz held by one Opus packet, read from its first byte (RFC 6716, section 3.1). */
    fun packetSamples(packet: ByteArray): Int {
        if (packet.isEmpty()) return 0
        val toc = packet[0].toInt() and 0xFF
        val config = toc shr 3
        val frameSamples = when {
            config < 12 -> intArrayOf(480, 960, 1920, 2880)[config % 4]
            config < 16 -> intArrayOf(480, 960)[config % 2]
            else -> intArrayOf(120, 240, 480, 960)[config % 4]
        }
        val frames = when (toc and 3) {
            0 -> 1
            3 -> if (packet.size > 1) packet[1].toInt() and 0x3F else 0
            else -> 2
        }
        return frameSamples * frames
    }

    /** Pre-skip written in an "OpusHead" block found anywhere in [config], or null. */
    fun preSkipFrom(config: ByteArray): Int? {
        val magic = "OpusHead".toByteArray(Charsets.US_ASCII)
        for (start in 0..config.size - magic.size - 4) {
            if (magic.indices.all { config[start + it] == magic[it] }) {
                val low = config[start + 10].toInt() and 0xFF
                val high = config[start + 11].toInt() and 0xFF
                return low or (high shl 8)
            }
        }
        return null
    }

    private fun head(channels: Int, preSkip: Int, inputRate: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("OpusHead".toByteArray(Charsets.US_ASCII))
        out.write(1)
        out.write(channels)
        out.writeLe(preSkip.toLong(), 2)
        out.writeLe(inputRate.toLong(), 4)
        // Output gain 0, channel mapping family 0 (mono or stereo).
        out.writeLe(0L, 2)
        out.write(0)
        return out.toByteArray()
    }

    private fun tags(): ByteArray {
        val vendor = "OpenSticker".toByteArray(Charsets.US_ASCII)
        val out = ByteArrayOutputStream()
        out.write("OpusTags".toByteArray(Charsets.US_ASCII))
        out.writeLe(vendor.size.toLong(), 4)
        out.write(vendor)
        out.writeLe(0L, 4)
        return out.toByteArray()
    }

    private fun page(packets: List<ByteArray>, position: Long, flags: Int, sequence: Int): ByteArray {
        val lacing = ByteArrayOutputStream()
        val body = ByteArrayOutputStream()
        for (packet in packets) {
            repeat(packet.size / 255) { lacing.write(255) }
            lacing.write(packet.size % 255)
            body.write(packet)
        }
        val out = ByteArrayOutputStream()
        out.write("OggS".toByteArray(Charsets.US_ASCII))
        out.write(0)
        out.write(flags)
        out.writeLe(position, 8)
        out.writeLe(SERIAL.toLong(), 4)
        out.writeLe(sequence.toLong(), 4)
        // Checksum, filled in below.
        out.writeLe(0L, 4)
        out.write(lacing.size())
        out.write(lacing.toByteArray())
        out.write(body.toByteArray())
        val bytes = out.toByteArray()
        var crc = 0
        for (b in bytes) crc = (crc shl 8) xor CRC_TABLE[((crc ushr 24) xor (b.toInt() and 0xFF)) and 0xFF]
        for (i in 0 until 4) bytes[22 + i] = (crc ushr (8 * i)).toByte()
        return bytes
    }

    private fun ByteArrayOutputStream.writeLe(value: Long, bytes: Int) {
        for (i in 0 until bytes) write((value ushr (8 * i)).toInt() and 0xFF)
    }
}
