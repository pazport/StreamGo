package app.flixgoplxy

import android.os.Handler
import android.os.Looper
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.metadata.MetadataOutput
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.test.core.app.ApplicationProvider
import app.flixgoplxy.player.AudioOutput
import app.flixgoplxy.player.DolbyVision
import app.flixgoplxy.player.MpvConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DecodersTest {

    @Test fun playerHasFfmpegAudioAndTheDolbyVisionVideoRenderer() {
        val renderers = AudioOutput.renderersFactory(ApplicationProvider.getApplicationContext(), passthrough = true)
            .createRenderers(
                Handler(Looper.getMainLooper()),
                object : VideoRendererEventListener {},
                object : AudioRendererEventListener {},
                TextOutput { },
                MetadataOutput { },
            )
        val names = renderers.map { it.javaClass.name }
        assertTrue(names.toString(), renderers.any { it is DolbyVision.Renderer })
        assertTrue(names.toString(), "androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer" in names)
        assertFalse(names.toString(), names.any { it.contains("FfmpegVideoRenderer") })
        // The device's own audio decoders still come first.
        assertTrue(names.indexOf("androidx.media3.exoplayer.audio.MediaCodecAudioRenderer") <
            names.indexOf("androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer"))
    }

    @Test fun mpvRunsOnArmOnly() {
        assertTrue(MpvConfig.isSupported(arrayOf("arm64-v8a", "armeabi-v7a"), 30))
        // Fire OS 5 and 6 (Android 7 and earlier): the bundled mpv needs Android 8.
        assertFalse(MpvConfig.isSupported(arrayOf("arm64-v8a", "armeabi-v7a"), 25))
        assertTrue(MpvConfig.isSupported(arrayOf("armeabi-v7a"), 26))
        assertFalse(MpvConfig.isSupported(arrayOf("x86_64"), 30))
    }

    @Test fun mpvDecodesItselfWhenItDrawsThePicture() {
        fun opts(dv: Boolean) = MpvConfig.options(dv, false, 120, 512, emptyList(), emptyMap()).toMap()
        // Frames copied out of hardware decoders come out purple/green with 10-bit 4K on many devices.
        assertEquals("no", opts(false)["hwdec"])
        // Hardware decoders drop the Dolby Vision data mpv needs for correct colours.
        assertEquals("no", opts(true)["hwdec"])
        assertEquals("gpu-next,gpu", opts(true)["vo"])
        assertEquals("120", opts(false)["cache-secs"])
        assertEquals("512MiB", opts(false)["demuxer-max-bytes"])
        assertFalse(opts(false).containsKey("audio-spdif"))
    }

    @Test fun mpvHeadersAndPassthrough() {
        val o = MpvConfig.options(false, false, 60, 256, listOf("ac3", "eac3"),
            mapOf("X-Plex-Token" to "abc", "X-Plex-Device-Name" to "Box, living room")).toMap()
        assertEquals("ac3,eac3", o["audio-spdif"])
        assertEquals("X-Plex-Token: abc,X-Plex-Device-Name: Box\\, living room", o["http-header-fields"])
        val codecs = MpvConfig.passthroughCodecs { it == androidx.media3.common.MimeTypes.AUDIO_TRUEHD }
        assertEquals(listOf("truehd"), codecs)
    }

    @Test fun mpvTakingOverAStallDrawsHardwareFramesDirectly() {
        val o = MpvConfig.options(false, true, 120, 512, emptyList(), emptyMap()).toMap()
        assertEquals("mediacodec_embed", o["vo"])
        assertEquals("mediacodec", o["hwdec"])
        // Dolby Vision still needs mpv's renderer for its colours.
        assertEquals("gpu-next,gpu", MpvConfig.videoOutput(dolbyVision = true, direct = true))
    }

    @Test fun clock() {
        assertEquals("2:03", MpvConfig.clock(123.4))
        assertEquals("1:02:03", MpvConfig.clock(3723.0))
        assertEquals("0:00", MpvConfig.clock(-5.0))
    }
}
