package app.flixgoplxy

import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaFormat
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.test.core.app.ApplicationProvider
import app.flixgoplxy.player.DolbyVision
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.MediaCodecInfoBuilder
import org.robolectric.shadows.ShadowMediaCodecList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DolbyVisionTest {

    private fun dv(codecs: String?) = Format.Builder()
        .setSampleMimeType(MimeTypes.VIDEO_DOLBY_VISION)
        .setCodecs(codecs)
        .setWidth(3840).setHeight(2160).setFrameRate(23.976f)
        .build()

    @After fun clear() {
        ShadowMediaCodecList.reset()
        MediaCodecUtil.clearDecoderInfoCache()
    }

    /** A 4K HEVC Main 10 decoder, like most 4K TVs and boxes without Dolby Vision. */
    private fun addHevcDecoder() {
        val caps = MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
            .setMediaFormat(MediaFormat.createVideoFormat(MimeTypes.VIDEO_H265, 3840, 2160))
            .setIsEncoder(false)
            .setProfileLevels(arrayOf(
                CodecProfileLevel().apply { profile = CodecProfileLevel.HEVCProfileMain10; level = CodecProfileLevel.HEVCMainTierLevel51 },
            ))
            .setColorFormats(intArrayOf(0x7F420888))
            .build()
        ShadowMediaCodecList.addCodec(
            MediaCodecInfoBuilder.newBuilder()
                .setName("c2.test.hevc.decoder").setIsEncoder(false).setIsHardwareAccelerated(true)
                .setCapabilities(caps).build(),
        )
        MediaCodecUtil.clearDecoderInfoCache()
    }

    private fun renderer() = DolbyVision.Renderer.build(
        ApplicationProvider.getApplicationContext(),
        MediaCodecAdapter.Factory.getDefault(ApplicationProvider.getApplicationContext()),
        MediaCodecSelector.DEFAULT,
        false,
        Handler(Looper.getMainLooper()),
        object : VideoRendererEventListener {},
        5_000,
    )

    @Test fun readsProfileFromCodecs() {
        assertEquals(7, DolbyVision.profileOf("dvhe.07.06"))
        assertEquals(8, DolbyVision.profileOf("dvh1.08.06"))
        assertEquals(5, DolbyVision.profileOf("dvhe.05.06"))
        assertEquals(9, DolbyVision.profileOf("dvav.09.05"))
        assertNull(DolbyVision.profileOf("hvc1.2.4.L150.B0"))
        assertNull(DolbyVision.profileOf(null))
    }

    @Test fun profilesWithABasePictureBecomeThatCodec() {
        assertEquals(MimeTypes.VIDEO_H265, DolbyVision.asBaseLayer(dv("dvhe.07.06"))?.sampleMimeType)
        assertEquals(MimeTypes.VIDEO_H265, DolbyVision.asBaseLayer(dv("dvh1.08.06"))?.sampleMimeType)
        assertEquals(MimeTypes.VIDEO_H265, DolbyVision.asBaseLayer(dv("dvhe.04.06"))?.sampleMimeType)
        assertEquals(MimeTypes.VIDEO_H264, DolbyVision.asBaseLayer(dv("dvav.09.05"))?.sampleMimeType)
        val base = DolbyVision.asBaseLayer(dv("dvhe.07.06"))!!
        assertEquals(3840, base.width)
        assertEquals("hvc1.2.4.L150.B0", base.codecs)
    }

    @Test fun profile5AndOtherVideoAreLeftAlone() {
        assertNull(DolbyVision.asBaseLayer(dv("dvhe.05.06")))
        assertNull(DolbyVision.asBaseLayer(dv(null)))
        val hevc = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265).build()
        assertNull(DolbyVision.asBaseLayer(hevc))
        assertSame(hevc, DolbyVision.decodeAs(MediaCodecSelector.DEFAULT, hevc))
    }

    @Test fun profile7PlaysDirectlyOnAnHevcOnlyDevice() {
        addHevcDecoder()
        val support = renderer().supportsFormat(dv("dvhe.07.06")) and RendererCapabilities.FORMAT_SUPPORT_MASK
        assertEquals(C.FORMAT_HANDLED, support)
        assertTrue(DolbyVision.playsBaseLayer(dv("dvhe.07.06")))
        assertTrue(DolbyVision.describe(dv("dvhe.07.06"))!!.contains("HDR10"))
    }

    /** Like many TV boxes: the hardware HEVC decoder reports 1080p only, the software one 4K. */
    private fun addUnderReportingHardwareAndSoftwareDecoders() {
        fun codec(name: String, w: Int, h: Int, hardware: Boolean) {
            val caps = MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
                .setMediaFormat(MediaFormat.createVideoFormat(MimeTypes.VIDEO_H265, w, h))
                .setIsEncoder(false)
                .setProfileLevels(arrayOf(
                    CodecProfileLevel().apply { profile = CodecProfileLevel.HEVCProfileMain10; level = CodecProfileLevel.HEVCMainTierLevel51 },
                ))
                .setColorFormats(intArrayOf(0x7F420888))
                .build()
            ShadowMediaCodecList.addCodec(
                MediaCodecInfoBuilder.newBuilder().setName(name).setIsEncoder(false)
                    .setIsHardwareAccelerated(hardware).setIsSoftwareOnly(!hardware)
                    .setCapabilities(caps).build(),
            )
        }
        codec("OMX.google.hevc.decoder", 4096, 2304, hardware = false)
        codec("OMX.amlogic.hevc.decoder.awesome2", 1920, 1088, hardware = true)
        MediaCodecUtil.clearDecoderInfoCache()
    }

    @Test fun hardwareDecoderIsTriedFirstFor4k() {
        addUnderReportingHardwareAndSoftwareDecoders()
        val hevc4k = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265).setCodecs("hvc1.2.4.L150.B0")
            .setWidth(3840).setHeight(2160).setFrameRate(23.976f).build()
        val method = MediaCodecVideoRenderer::class.java.getDeclaredMethod(
            "getDecoderInfos", MediaCodecSelector::class.java, Format::class.java, Boolean::class.javaPrimitiveType,
        ).apply { isAccessible = true }
        // Media3 on its own would put the software decoder first, because it claims 4K...
        @Suppress("UNCHECKED_CAST")
        val stock = method.invoke(
            MediaCodecVideoRenderer(ApplicationProvider.getApplicationContext(), MediaCodecSelector.DEFAULT),
            MediaCodecSelector.DEFAULT, hevc4k, false,
        ) as List<MediaCodecInfo>
        assertEquals("OMX.google.hevc.decoder", stock.first().name)
        // ...the app's renderer tries the hardware one first.
        @Suppress("UNCHECKED_CAST")
        val ours = method.invoke(renderer(), MediaCodecSelector.DEFAULT, hevc4k, false) as List<MediaCodecInfo>
        assertEquals(listOf("OMX.amlogic.hevc.decoder.awesome2", "OMX.google.hevc.decoder"), ours.map { it.name })
    }

    @Test fun profile5StillHasNoDecoder() {
        addHevcDecoder()
        val support = renderer().supportsFormat(dv("dvhe.05.06")) and RendererCapabilities.FORMAT_SUPPORT_MASK
        assertEquals(C.FORMAT_UNSUPPORTED_SUBTYPE, support)
    }
}
