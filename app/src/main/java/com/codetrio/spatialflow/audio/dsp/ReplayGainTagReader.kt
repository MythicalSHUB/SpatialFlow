package com.codetrio.spatialflow.audio.dsp

import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.Charset
import java.util.Locale

data class ReplayGainTags(
    val trackGainDb: Float? = null,
    val trackPeak: Float? = null,
    val albumGainDb: Float? = null,
    val albumPeak: Float? = null
) {
    val hasAnyTag: Boolean get() = trackGainDb != null || albumGainDb != null

    /**
     * Resolves effective gain in dB honoring [mode], [preampDb], [untaggedPreampDb], and clipping guard.
     */
    fun resolveGainDb(
        mode: ReplayGainMode,
        preampDb: Float,
        untaggedPreampDb: Float,
        preventClipping: Boolean
    ): Float {
        if (mode == ReplayGainMode.OFF) return 0f
        val rawGain = when (mode) {
            ReplayGainMode.TRACK -> trackGainDb ?: albumGainDb
            ReplayGainMode.ALBUM -> albumGainDb ?: trackGainDb
            ReplayGainMode.OFF -> null
        } ?: return untaggedPreampDb.coerceIn(-12f, 12f)

        val peak = when (mode) {
            ReplayGainMode.TRACK -> trackPeak ?: albumPeak
            ReplayGainMode.ALBUM -> albumPeak ?: trackPeak
            ReplayGainMode.OFF -> null
        } ?: 1.0f

        var gainDb = rawGain + preampDb
        if (preventClipping && peak > 0.001f) {
            val maxSafeGainDb = -20.0 * kotlin.math.log10(peak.toDouble())
            if (gainDb > maxSafeGainDb) {
                gainDb = maxSafeGainDb.toFloat()
            }
        }
        return gainDb.coerceIn(-18f, 18f)
    }
}

/**
 * Pure-Kotlin lightweight ReplayGain tag reader (FLAC Vorbis Comments, ID3v2 TXXX, Ogg/Opus headers).
 * Always invoke on `Dispatchers.IO`.
 */
object ReplayGainTagReader {

    private val gainNumberRegex = Regex("""([+-]?\d+(?:\.\d+)?)""")

    fun readFromFile(path: String?): ReplayGainTags? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.canRead() || file.length() < 16L) return null
        return runCatching {
            val header = ByteArray(4)
            RandomAccessFile(file, "r").use { raf ->
                raf.readFully(header)
                val sig = String(header, Charsets.ISO_8859_1)
                when {
                    sig == "fLaC" -> readFlacVorbisComments(raf)
                    sig.startsWith("ID3") -> readId3v2Tags(raf, header)
                    sig == "OggS" -> readOggVorbisComments(raf)
                    else -> null
                }
            }
        }.getOrNull()?.takeIf { it.hasAnyTag }
    }

    /** Parses normalized key/value tag pairs (unit-testable on JVM without filesystem). */
    fun parseTagPairs(pairs: Map<String, String>): ReplayGainTags {
        var tGain: Float? = null
        var tPeak: Float? = null
        var aGain: Float? = null
        var aPeak: Float? = null
        for ((k, v) in pairs) {
            when (k.trim().uppercase(Locale.US)) {
                "REPLAYGAIN_TRACK_GAIN" -> tGain = parseDb(v)
                "REPLAYGAIN_TRACK_PEAK" -> tPeak = parsePeak(v)
                "REPLAYGAIN_ALBUM_GAIN" -> aGain = parseDb(v)
                "REPLAYGAIN_ALBUM_PEAK" -> aPeak = parsePeak(v)
                "R128_TRACK_GAIN" -> if (tGain == null) tGain = v.trim().toFloatOrNull()?.div(256f)
                "R128_ALBUM_GAIN" -> if (aGain == null) aGain = v.trim().toFloatOrNull()?.div(256f)
            }
        }
        return ReplayGainTags(tGain, tPeak, aGain, aPeak)
    }

    private fun parseDb(raw: String): Float? =
        gainNumberRegex.find(raw)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.coerceIn(-24f, 24f)

    private fun parsePeak(raw: String): Float? =
        gainNumberRegex.find(raw)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.coerceIn(0.01f, 4.0f)

    private fun readFlacVorbisComments(raf: RandomAccessFile): ReplayGainTags? {
        val fileLen = raf.length()
        var isLast = false
        val map = HashMap<String, String>()
        while (!isLast && raf.filePointer + 4 <= fileLen) {
            val b0 = raf.readUnsignedByte()
            isLast = (b0 and 0x80) != 0
            val blockType = b0 and 0x7F
            val len = (raf.readUnsignedByte() shl 16) or (raf.readUnsignedByte() shl 8) or raf.readUnsignedByte()
            if (len < 0 || raf.filePointer + len > fileLen) break
            if (blockType == 4 && len <= 256 * 1024) {
                val block = ByteArray(len)
                raf.readFully(block)
                parseVorbisCommentBlock(block, 0, block.size, map)
                return parseTagPairs(map)
            } else {
                raf.skipBytes(len)
            }
        }
        return null
    }

    private fun readOggVorbisComments(raf: RandomAccessFile): ReplayGainTags? {
        val scanLen = minOf(raf.length(), 64 * 1024L).toInt()
        raf.seek(0L)
        val buf = ByteArray(scanLen)
        raf.readFully(buf)
        val map = HashMap<String, String>()
        val opusTag = "OpusTags".toByteArray(Charsets.ISO_8859_1)
        val opusIdx = indexOfBytes(buf, opusTag)
        if (opusIdx >= 0) {
            parseVorbisCommentBlock(buf, opusIdx + opusTag.size, buf.size, map)
            return parseTagPairs(map)
        }
        val vorbisTag = byteArrayOf(0x03, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte())
        val vIdx = indexOfBytes(buf, vorbisTag)
        if (vIdx >= 0) {
            parseVorbisCommentBlock(buf, vIdx + vorbisTag.size, buf.size, map)
            return parseTagPairs(map)
        }
        return null
    }

    private fun parseVorbisCommentBlock(data: ByteArray, start: Int, end: Int, out: MutableMap<String, String>) {
        var pos = start
        if (pos + 4 > end) return
        val vendorLen = readLeInt(data, pos)
        pos += 4 + vendorLen
        if (vendorLen < 0 || pos + 4 > end) return
        val count = readLeInt(data, pos).coerceIn(0, 512)
        pos += 4
        for (i in 0 until count) {
            if (pos + 4 > end) break
            val entryLen = readLeInt(data, pos)
            pos += 4
            if (entryLen < 0 || pos + entryLen > end) break
            val entry = String(data, pos, entryLen, Charsets.UTF_8)
            pos += entryLen
            val eq = entry.indexOf('=')
            if (eq > 0) {
                val key = entry.substring(0, eq)
                if (key.contains("REPLAYGAIN", ignoreCase = true) || key.contains("R128", ignoreCase = true)) {
                    out[key] = entry.substring(eq + 1)
                }
            }
        }
    }

    private fun readId3v2Tags(raf: RandomAccessFile, header: ByteArray): ReplayGainTags? {
        val major = header[3].toInt() and 0xFF
        val rest = ByteArray(6)
        raf.readFully(rest)
        val tagSize = ((rest[2].toInt() and 0x7F) shl 21) or
            ((rest[3].toInt() and 0x7F) shl 14) or
            ((rest[4].toInt() and 0x7F) shl 7) or
            (rest[5].toInt() and 0x7F)
        val readSize = tagSize.coerceIn(0, 256 * 1024)
        if (readSize < 12) return null
        val buf = ByteArray(readSize)
        val actual = raf.read(buf)
        if (actual < 12) return null

        val map = HashMap<String, String>()
        var pos = 0
        while (pos + 10 <= actual) {
            val id = String(buf, pos, 4, Charsets.ISO_8859_1)
            if (id[0] == '\u0000') break
            val frameSize = if (major >= 4) {
                ((buf[pos + 4].toInt() and 0x7F) shl 21) or
                    ((buf[pos + 5].toInt() and 0x7F) shl 14) or
                    ((buf[pos + 6].toInt() and 0x7F) shl 7) or
                    (buf[pos + 7].toInt() and 0x7F)
            } else {
                ((buf[pos + 4].toInt() and 0xFF) shl 24) or
                    ((buf[pos + 5].toInt() and 0xFF) shl 16) or
                    ((buf[pos + 6].toInt() and 0xFF) shl 8) or
                    (buf[pos + 7].toInt() and 0xFF)
            }
            pos += 10
            if (frameSize <= 0 || pos + frameSize > actual) break
            if (id == "TXXX" && frameSize > 2) {
                val enc = buf[pos].toInt() and 0xFF
                val charset: Charset = when (enc) {
                    1 -> Charsets.UTF_16
                    2 -> Charsets.UTF_16BE
                    3 -> Charsets.UTF_8
                    else -> Charsets.ISO_8859_1
                }
                val text = String(buf, pos + 1, frameSize - 1, charset)
                val nul = text.indexOf('\u0000')
                if (nul > 0) {
                    val key = text.substring(0, nul)
                    val value = text.substring(nul + 1).trim('\u0000', ' ')
                    if (key.contains("REPLAYGAIN", ignoreCase = true) || key.contains("R128", ignoreCase = true)) {
                        map[key] = value
                    }
                }
            }
            pos += frameSize
        }
        return parseTagPairs(map)
    }

    private fun readLeInt(data: ByteArray, pos: Int): Int =
        (data[pos].toInt() and 0xFF) or
            ((data[pos + 1].toInt() and 0xFF) shl 8) or
            ((data[pos + 2].toInt() and 0xFF) shl 16) or
            ((data[pos + 3].toInt() and 0xFF) shl 24)

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
