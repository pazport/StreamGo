package app.flixgoplxy.player

import android.content.Context
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener

/**
 * Dolby Vision on devices without a Dolby Vision decoder.
 *
 * Profiles 4, 7 and 8 carry an ordinary HEVC (HDR10 or HLG) picture with the Dolby Vision
 * data on top; profile 9 carries AVC and profile 10 AV1. A device with no decoder for the
 * file's Dolby Vision profile can still play that base picture directly, in full 4K HDR,
 * instead of asking the server to convert the whole file. Media3 does this itself for some
 * profiles, but not profile 7, the usual one in 4K Blu-ray remuxes.
 *
 * Profile 5 has no compatible base picture (its colours only look right through a Dolby
 * Vision decoder), so it's left alone and still goes to the server.
 */
@OptIn(UnstableApi::class)
object DolbyVision {

    /** Dolby Vision profile from a codecs string such as "dvhe.07.06" or "dvh1.08.06". */
    fun profileOf(codecs: String?): Int? {
        val parts = codecs?.trim()?.split('.') ?: return null
        if (parts.size < 2 || parts[0].lowercase() !in DV_PREFIXES) return null
        return parts[1].toIntOrNull()
    }

    /** The base picture's mime type for [profile], or null when there's none to play. */
    fun baseLayerMime(profile: Int?): String? = when (profile) {
        4, 7, 8 -> MimeTypes.VIDEO_H265
        9 -> MimeTypes.VIDEO_H264
        10 -> MimeTypes.VIDEO_AV1
        else -> null
    }

    /** [format] as its base picture, or null when it isn't Dolby Vision with one. */
    fun asBaseLayer(format: Format): Format? {
        if (format.sampleMimeType != MimeTypes.VIDEO_DOLBY_VISION) return null
        val mime = baseLayerMime(profileOf(format.codecs)) ?: return null
        return format.buildUpon()
            .setSampleMimeType(mime)
            // Describe it as the base codec, so decoder checks look at the right profile:
            // HEVC Main 10 level 5, AVC High, or AV1 Main 10-bit.
            .setCodecs(
                when (mime) {
                    MimeTypes.VIDEO_H265 -> "hvc1.2.4.L150.B0"
                    MimeTypes.VIDEO_H264 -> "avc1.640033"
                    else -> "av01.0.13M.10"
                },
            )
            .build()
    }

    /** Whether this device has a decoder that handles [format] as Dolby Vision. */
    private fun hasDolbyVisionDecoder(selector: MediaCodecSelector, format: Format, secure: Boolean): Boolean =
        runCatching {
            selector.getDecoderInfos(MimeTypes.VIDEO_DOLBY_VISION, secure, false)
                .any { it.isFormatSupported(format) }
        }.getOrDefault(false)

    /** What the renderer should decode [format] as on this device. */
    fun decodeAs(selector: MediaCodecSelector, format: Format, secure: Boolean = false): Format {
        val base = asBaseLayer(format) ?: return format
        return if (hasDolbyVisionDecoder(selector, format, secure)) format else base
    }

    /** True when this device plays [format] as its base picture rather than as Dolby Vision. */
    fun playsBaseLayer(format: Format?): Boolean =
        format != null && decodeAs(MediaCodecSelector.DEFAULT, format) !== format

    /** Short description for the stats overlay, e.g. "Dolby Vision 7, playing its HDR10 layer". */
    fun describe(format: Format?): String? {
        if (format?.sampleMimeType != MimeTypes.VIDEO_DOLBY_VISION) return null
        val profile = profileOf(format.codecs)
        val name = "Dolby Vision" + (profile?.let { " $it" } ?: "")
        return if (playsBaseLayer(format)) "$name, playing its ${if (profile == 9 || profile == 10) "base" else "HDR10"} layer (no DV decoder)" else name
    }

    private val DV_PREFIXES = setOf("dvhe", "dvh1", "dvav", "dva1", "dav1")

    /**
     * The app's video renderer: decodes Dolby Vision as its base picture when [decodeAs] says
     * so, and tries hardware decoders before software ones ([VideoDecoders.hardwareFirst]).
     */
    class Renderer(builder: MediaCodecVideoRenderer.Builder) : MediaCodecVideoRenderer(builder) {

        override fun supportsFormat(mediaCodecSelector: MediaCodecSelector, format: Format): Int =
            super.supportsFormat(mediaCodecSelector, decodeAs(mediaCodecSelector, format))

        override fun getDecoderInfos(
            mediaCodecSelector: MediaCodecSelector,
            format: Format,
            requiresSecureDecoder: Boolean,
        ): List<MediaCodecInfo> = VideoDecoders.hardwareFirst(
            super.getDecoderInfos(
                mediaCodecSelector, decodeAs(mediaCodecSelector, format, requiresSecureDecoder), requiresSecureDecoder,
            ),
        )

        override fun onInputFormatChanged(formatHolder: FormatHolder): DecoderReuseEvaluation? {
            formatHolder.format?.let { formatHolder.format = decodeAs(MediaCodecSelector.DEFAULT, it) }
            return super.onInputFormatChanged(formatHolder)
        }

        companion object {
            fun build(
                context: Context,
                codecAdapterFactory: MediaCodecAdapter.Factory,
                selector: MediaCodecSelector,
                enableDecoderFallback: Boolean,
                handler: Handler,
                listener: VideoRendererEventListener,
                allowedJoiningTimeMs: Long,
            ) = Renderer(
                MediaCodecVideoRenderer.Builder(context)
                    .setCodecAdapterFactory(codecAdapterFactory)
                    .setMediaCodecSelector(selector)
                    .setAllowedJoiningTimeMs(allowedJoiningTimeMs)
                    .setEnableDecoderFallback(enableDecoderFallback)
                    .setEventHandler(handler)
                    .setEventListener(listener)
                    .setMaxDroppedFramesToNotify(DefaultRenderersFactory.MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY),
            )
        }
    }
}
