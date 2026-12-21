package com.aitouchingworld.app.platform

import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import com.aitouchingworld.app.domain.PcmTools
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import kotlin.math.max
import kotlin.math.roundToInt

class VideoFrameExtractor {
    /**
     * Extracts up to [maxFrames] evenly spaced key moments as JPEG Base64 strings.
     * Frames are rotated according to video metadata and downscaled to [maxSide].
     */
    fun extractFramesBase64(
        videoFile: File,
        maxFrames: Int = 4,
        maxSide: Int = 1024,
        quality: Int = 80
    ): List<String> {
        val retriever = MediaMetadataRetriever()
        val result = ArrayList<String>()
        try {
            retriever.setDataSource(videoFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val count = maxFrames.coerceIn(1, 6)
            val fractions = when {
                count == 1 -> listOf(0.5)
                count <= 4 -> listOf(0.1, 0.37, 0.64, 0.9).take(count)
                else -> List(count) { i -> 0.08 + 0.84 * i / (count - 1) }
            }

            for (fraction in fractions) {
                val timeUs = if (durationMs > 0L) (durationMs * 1000.0 * fraction).toLong() else 0L
                val raw = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: runCatching { retriever.getFrameAtTime() }.getOrNull()
                    ?: continue

                var oriented = raw
                if (rotation != 0) {
                    oriented = rotate(raw, rotation)
                    raw.recycle()
                }
                val scaled = scaleDown(oriented, maxSide)
                if (scaled !== oriented) oriented.recycle()
                val stream = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(10, 100), stream)
                scaled.recycle()
                val encoded = Base64.getEncoder().encodeToString(stream.toByteArray())
                if (encoded.isNotEmpty()) result.add(encoded)
            }
        } catch (e: Exception) {
            // Caller treats an empty list as "could not extract frames".
        } finally {
            runCatching { retriever.release() }
        }
        return result.take(maxFrames.coerceIn(1, 6))
    }

    private fun rotate(source: Bitmap, degrees: Int): Bitmap {
        val matrix = Matrix()
        matrix.postRotate(degrees.toFloat())
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun scaleDown(source: Bitmap, maxSide: Int): Bitmap {
        val longest = max(source.width, source.height)
        if (longest <= maxSide) return source
        val scale = maxSide.toFloat() / longest.toFloat()
        val width = max(1, (source.width * scale).roundToInt())
        val height = max(1, (source.height * scale).roundToInt())
        return Bitmap.createScaledBitmap(source, width, height, true)
    }
}

class AudioWavExtractor {
    /**
     * Decodes the first audio track of [file] (AAC in the CameraX MP4) to 16-bit PCM,
     * downmixes to mono, resamples to [targetRate] and returns a WAV file as Base64.
     * Returns null on any codec/layout problem; callers degrade to frame-only analysis.
     */
    fun extractWavBase64(file: File, targetRate: Int = 16_000): String? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)
                val mime = candidate.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = candidate
                    break
                }
            }
            if (trackIndex < 0 || format == null) return null

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            extractor.selectTrack(trackIndex)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val pcmOut = ByteArrayOutputStream()
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var loops = 0
            while (!outputDone && loops++ < 6000) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inIndex)
                        if (inputBuffer != null) {
                            val sampleSize = extractor.readSampleData(inputBuffer, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIndex, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                    outIndex == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                    outIndex >= 0 -> {
                        if (bufferInfo.size > 0) {
                            val outputBuffer = codec.getOutputBuffer(outIndex)
                            if (outputBuffer != null) {
                                val chunk = ByteArray(bufferInfo.size)
                                outputBuffer.position(bufferInfo.offset)
                                outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                                outputBuffer.get(chunk)
                                pcmOut.write(chunk)
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            outputDone = true
                        }
                    }
                }
                if (pcmOut.size() > 6_000_000) break
            }

            val bytes = pcmOut.toByteArray()
            if (bytes.size < 2) return null
            val shorts = ShortArray(bytes.size / 2) { i ->
                val lo = bytes[2 * i].toInt() and 0xFF
                val hi = bytes[2 * i + 1].toInt() shl 8
                (hi or lo).toShort()
            }
            val mono = PcmTools.mixToMono(shorts, channels)
            val resampled = PcmTools.resampleMono(mono, sampleRate, targetRate)
            if (resampled.isEmpty()) return null
            return PcmTools.wavBase64(resampled, targetRate)
        } catch (e: Exception) {
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}
