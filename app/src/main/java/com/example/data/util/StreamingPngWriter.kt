package com.example.data.util

import android.graphics.Bitmap
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

/**
 * Pure-Kotlin streaming PNG encoder that writes vertical Bitmap slices sequentially into
 * a single lossless 24-bit RGB PNG file without ever holding more than one small Bitmap in memory.
 */
class StreamingPngWriter(
    outFile: File,
    private val width: Int,
    private val totalHeight: Int
) : Closeable {

    private val fos = FileOutputStream(outFile)
    private val rawOut = DataOutputStream(BufferedOutputStream(fos, 64 * 1024))
    private val idatChunkOut = PngIdatChunkStream(rawOut)
    private val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
    private val zlibOut = DeflaterOutputStream(idatChunkOut, deflater, 32 * 1024)

    private val pixelRow = IntArray(width)
    private val scanlineBytes = ByteArray(1 + width * 3)
    private var rowsWritten = 0
    private var closed = false

    init {
        require(width > 0 && totalHeight > 0) { "PNG dimensions must be positive." }
        writePngHeader()
    }

    private fun writePngHeader() {
        // Standard 8-byte PNG signature
        rawOut.write(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10))
        // IHDR: width, height, bitDepth=8, colorType=2 (Truecolor RGB), compression=0, filter=0, interlace=0
        val ihdr = ByteArray(13)
        putIntBE(ihdr, 0, width)
        putIntBE(ihdr, 4, totalHeight)
        ihdr[8] = 8
        ihdr[9] = 2
        ihdr[10] = 0
        ihdr[11] = 0
        ihdr[12] = 0
        writeChunk(rawOut, "IHDR", ihdr)
    }

    fun writeBitmapSlice(slice: Bitmap) {
        check(!closed) { "StreamingPngWriter is already closed." }
        val sliceW = minOf(width, slice.width)
        val remainingRows = (totalHeight - rowsWritten).coerceAtLeast(0)
        val rowsToWrite = minOf(slice.height, remainingRows)
        if (rowsToWrite <= 0) return

        scanlineBytes[0] = 0 // Filter type 0 (None)
        for (y in 0 until rowsToWrite) {
            slice.getPixels(pixelRow, 0, width, 0, y, sliceW, 1)
            var outIdx = 1
            for (x in 0 until width) {
                val argb = if (x < sliceW) pixelRow[x] else 0xFFFFFFFF.toInt()
                scanlineBytes[outIdx++] = ((argb ushr 16) and 0xFF).toByte()
                scanlineBytes[outIdx++] = ((argb ushr 8) and 0xFF).toByte()
                scanlineBytes[outIdx++] = (argb and 0xFF).toByte()
            }
            zlibOut.write(scanlineBytes, 0, scanlineBytes.size)
            rowsWritten++
        }
    }

    fun finishAndSync() {
        if (closed) return
        closed = true
        try {
            // Pad any remaining rows with crisp white if document shrunk slightly
            if (rowsWritten < totalHeight) {
                scanlineBytes[0] = 0
                for (i in 1 until scanlineBytes.size) scanlineBytes[i] = 0xFF.toByte()
                while (rowsWritten < totalHeight) {
                    zlibOut.write(scanlineBytes, 0, scanlineBytes.size)
                    rowsWritten++
                }
            }
            zlibOut.finish()
            idatChunkOut.flushChunk()
            writeChunk(rawOut, "IEND", ByteArray(0))
            rawOut.flush()
            fos.fd.sync()
        } finally {
            runCatching { zlibOut.close() }
            runCatching { deflater.end() }
            runCatching { rawOut.close() }
            runCatching { fos.close() }
        }
    }

    override fun close() {
        if (!closed) {
            finishAndSync()
        }
    }

    private class PngIdatChunkStream(
        private val dest: DataOutputStream
    ) : OutputStream() {
        private val buffer = ByteArray(64 * 1024)
        private var count = 0

        override fun write(b: Int) {
            buffer[count++] = b.toByte()
            if (count == buffer.size) flushChunk()
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            var offset = off
            var remaining = len
            while (remaining > 0) {
                val space = buffer.size - count
                val chunk = minOf(space, remaining)
                System.arraycopy(b, offset, buffer, count, chunk)
                count += chunk
                offset += chunk
                remaining -= chunk
                if (count == buffer.size) flushChunk()
            }
        }

        fun flushChunk() {
            if (count <= 0) return
            writeChunk(dest, "IDAT", buffer, count)
            count = 0
        }
    }

    companion object {
        private fun putIntBE(dst: ByteArray, offset: Int, value: Int) {
            dst[offset] = (value ushr 24).toByte()
            dst[offset + 1] = (value ushr 16).toByte()
            dst[offset + 2] = (value ushr 8).toByte()
            dst[offset + 3] = value.toByte()
        }

        private fun writeChunk(
            dest: DataOutputStream,
            type: String,
            data: ByteArray,
            length: Int = data.size
        ) {
            val typeBytes = type.toByteArray(Charsets.US_ASCII)
            dest.writeInt(length)
            dest.write(typeBytes, 0, 4)
            if (length > 0) {
                dest.write(data, 0, length)
            }
            val crc = CRC32()
            crc.update(typeBytes, 0, 4)
            if (length > 0) {
                crc.update(data, 0, length)
            }
            dest.writeInt(crc.value.toInt())
        }
    }
}
