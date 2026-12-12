package app.flixgoplxy.player

import android.content.Context
import android.os.Handler
import android.media.MediaCodecList
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink

/**
 * Audio output: passthrough of Dolby/DTS bitstreams to a TV, soundbar or AV receiver when
 * the connected output accepts them, and the codec to ask the server for when it doesn't.
 */
@OptIn(UnstableApi::class)
object AudioOutput {

    /**
     * Renderers with decoder fallback on, FFmpeg audio decoders after the device's own. With [passthrough] on, ExoPlayer reads what the
     * HDMI/optical output reports and sends AC3, E-AC3 (Atmos), DTS, DTS-HD and TrueHD to it
     * undecoded. With it off, the device always decodes (stereo or PCM surround).
     */
    fun renderersFactory(context: Context, passthrough: Boolean): DefaultRenderersFactory =
        object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink {
                val builder = if (passthrough) DefaultAudioSink.Builder(context)
                else DefaultAudioSink.Builder().setAudioCapabilities(AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
                return builder
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }

            // Swap the standard video renderer for one that plays Dolby Vision's HDR10 layer
            // on devices that can't decode the Dolby Vision itself.
            override fun buildVideoRenderers(
                context: Context,
                extensionRendererMode: Int,
                mediaCodecSelector: MediaCodecSelector,
                enableDecoderFallback: Boolean,
                eventHandler: Handler,
                eventListener: VideoRendererEventListener,
                allowedVideoJoiningTimeMs: Long,
                out: ArrayList<Renderer>,
            ) {
                val built = ArrayList<Renderer>()
                super.buildVideoRenderers(
                    context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback,
                    eventHandler, eventListener, allowedVideoJoiningTimeMs, built,
                )
                // FFmpeg's experimental video renderer is left out: mpv handles those files.
                built.removeAll { it.javaClass.name.contains(".ffmpeg.") }
                val i = built.indexOfFirst { it is MediaCodecVideoRenderer }
                if (i >= 0) {
                    built[i] = DolbyVision.Renderer.build(
                        context, codecAdapterFactory, mediaCodecSelector, enableDecoderFallback,
                        eventHandler, eventListener, allowedVideoJoiningTimeMs,
                    )
                }
                out.addAll(built)
            }
        }.setEnableDecoderFallback(true)
            // FFmpeg decodes any audio the device can't decode or pass through itself.
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)

    /** Whether this output takes [mime] as a bitstream right now. */
    fun canPassThrough(context: Context, mime: String, channels: Int = 6): Boolean = runCatching {
        val format = Format.Builder().setSampleMimeType(mime).setChannelCount(channels).setSampleRate(48_000).build()
        AudioCapabilities.getCapabilities(context).isPassthroughPlaybackSupported(format)
    }.getOrDefault(false)

    private fun hasDecoder(mime: String): Boolean = runCatching {
        MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.any { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        }
    }.getOrDefault(false)

    /**
     * Codec for the server to convert audio to: surround (E-AC3, then AC3) when this device can
     * pass it through or decode it, else AAC, which every Android device decodes.
     */
    fun conversionTarget(context: Context, passthrough: Boolean): String = when {
        (passthrough && canPassThrough(context, MimeTypes.AUDIO_E_AC3)) || hasDecoder(MimeTypes.AUDIO_E_AC3) -> "eac3"
        (passthrough && canPassThrough(context, MimeTypes.AUDIO_AC3)) || hasDecoder(MimeTypes.AUDIO_AC3) -> "ac3"
        else -> "aac"
    }

    /** Short name for the stats overlay, e.g. "TrueHD 7.1". */
    fun describe(format: Format): String {
        val name = when (format.sampleMimeType) {
            MimeTypes.AUDIO_TRUEHD -> "TrueHD"
            MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Digital+ Atmos"
            MimeTypes.AUDIO_E_AC3 -> "Dolby Digital+"
            MimeTypes.AUDIO_AC3 -> "Dolby Digital"
            MimeTypes.AUDIO_AC4 -> "AC-4"
            MimeTypes.AUDIO_DTS -> "DTS"
            MimeTypes.AUDIO_DTS_HD -> "DTS-HD"
            MimeTypes.AUDIO_DTS_EXPRESS -> "DTS Express"
            MimeTypes.AUDIO_DTS_X -> "DTS:X"
            MimeTypes.AUDIO_AAC -> "AAC"
            MimeTypes.AUDIO_FLAC -> "FLAC"
            MimeTypes.AUDIO_OPUS -> "Opus"
            MimeTypes.AUDIO_RAW -> "PCM"
            else -> format.sampleMimeType?.substringAfter('/')?.uppercase() ?: "Audio"
        }
        val ch = when (val c = format.channelCount) {
            Format.NO_VALUE -> ""
            1 -> " mono"; 2 -> " stereo"; 6 -> " 5.1"; 8 -> " 7.1"
            else -> " ${c}ch"
        }
        return name + ch
    }
}
