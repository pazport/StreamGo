package app.flixgoplxy.player

import android.os.Build

/** mpv's options for a file, kept apart from the activity so they can be tested. */
object MpvConfig {

    /** The ABIs the bundled mpv libraries are built for. */
    private val ABIS = setOf("arm64-v8a", "armeabi-v7a")

    /** Whether this device can run the bundled mpv. */
    fun isSupported(abis: Array<String> = Build.SUPPORTED_ABIS, sdk: Int = Build.VERSION.SDK_INT): Boolean =
        sdk >= 26 && abis.any { it in ABIS }

    /**
     * Options set before mpv starts.
     *  - [direct]: hardware decoding straight to the screen ([videoOutput]).
     *  - [dolbyVision]: the file is Dolby Vision. Its colours are only right after mpv's
     *    libplacebo renderer (gpu-next) applies the Dolby Vision data, which needs software
     *    decoding: Android's hardware decoders drop that data.
     *  - [passthrough]: codecs to send undecoded to the TV/receiver, in mpv's names.
     *  - [headers]: HTTP headers for the server.
     */
    fun options(
        dolbyVision: Boolean,
        direct: Boolean,
        bufferSeconds: Int,
        bufferMb: Int,
        passthrough: List<String>,
        headers: Map<String, String>,
    ): List<Pair<String, String>> = buildList {
        add("config" to "no")
        add("vo" to videoOutput(dolbyVision, direct))
        if (direct && !dolbyVision) {
            // The device's hardware decoder draws straight to the screen: fast, handles 10-bit
            // HDR and keeps HDR output. (No on-screen subtitles in this mode.)
            add("hwdec" to "mediacodec")
        } else {
            add("gpu-context" to "android")
            add("opengl-es" to "yes")
            // mpv decodes the video itself. Copying frames out of the hardware decoder gives wrong
            // colours (a purple or green screen) with 10-bit 4K on many devices, so it isn't used:
            // video the hardware decoder can handle goes the direct way instead.
            add("hwdec" to "no")
        }
        add("hwdec-codecs" to "all")
        add("vd-lavc-threads" to "0")
        add("framedrop" to "vo")
        add("tone-mapping" to "auto")
        add("ao" to "audiotrack,opensles")
        if (passthrough.isNotEmpty()) add("audio-spdif" to passthrough.joinToString(","))
        add("cache" to "yes")
        add("cache-secs" to bufferSeconds.toString())
        add("demuxer-readahead-secs" to bufferSeconds.toString())
        add("demuxer-max-bytes" to "${bufferMb}MiB")
        add("demuxer-max-back-bytes" to "64MiB")
        add("keep-open" to "no")
        add("idle" to "yes")
        add("force-window" to "no")
        add("input-default-bindings" to "no")
        add("save-position-on-quit" to "no")
        add("network-timeout" to "30")
        // A list option: each entry is "Name: value", and commas inside values must be escaped.
        if (headers.isNotEmpty()) {
            add("http-header-fields" to headers.entries.joinToString(",") { (k, v) -> "$k: ${v.replace(",", "\\,")}" })
        }
    }

    /**
     * mpv's video output. [direct]: the codec has a hardware decoder (the main player just
     * didn't manage with it), so let it draw to the screen itself. Otherwise mpv's renderer,
     * with a fallback for older GPUs.
     */
    fun videoOutput(dolbyVision: Boolean, direct: Boolean) =
        if (direct && !dolbyVision) "mediacodec_embed" else "gpu-next,gpu"

    /**
     * Whether this device has a hardware decoder for video of type [mime], at [width] x [height]
     * when given (a 1080p-only Fire TV Stick has an HEVC decoder, but not one for 4K).
     */
    fun hasHardwareDecoder(mime: String, width: Int = 0, height: Int = 0): Boolean = runCatching {
        android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
                (if (Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated
                else !info.name.startsWith("OMX.google.", true) && !info.name.startsWith("c2.android.", true)) &&
                (width <= 0 || height <= 0 || runCatching {
                    val caps = info.getCapabilitiesForType(info.supportedTypes.first { it.equals(mime, ignoreCase = true) }).videoCapabilities
                    caps == null || caps.isSizeSupported(width, height) || caps.isSizeSupported(height, width)
                }.getOrDefault(true))
        }
    }.getOrDefault(false)

    /**
     * Whether handing a video the main player couldn't play to mpv is worth it. Without a
     * hardware decoder for it, mpv decodes on the CPU, which TV sticks and boxes manage up to
     * 1080p; above that it stutters and keeps buffering, so the server converting it to 1080p
     * plays better.
     */
    fun worthTrying(hardwareDecoder: Boolean, width: Int, height: Int): Boolean =
        hardwareDecoder || width <= 0 || height <= 0 || width.toLong() * height <= 1920L * 1088

    /** mpv's names for the codecs this output takes as bitstreams. */
    fun passthroughCodecs(canPass: (String) -> Boolean): List<String> = buildList {
        if (canPass(androidx.media3.common.MimeTypes.AUDIO_AC3)) add("ac3")
        if (canPass(androidx.media3.common.MimeTypes.AUDIO_E_AC3)) add("eac3")
        if (canPass(androidx.media3.common.MimeTypes.AUDIO_DTS)) add("dts")
        if (canPass(androidx.media3.common.MimeTypes.AUDIO_DTS_HD)) add("dts-hd")
        if (canPass(androidx.media3.common.MimeTypes.AUDIO_TRUEHD)) add("truehd")
    }

    /** "1:02:03" or "2:03". */
    fun clock(seconds: Double): String {
        val t = seconds.coerceAtLeast(0.0).toLong()
        val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}
