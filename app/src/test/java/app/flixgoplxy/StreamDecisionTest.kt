package app.flixgoplxy

import app.flixgoplxy.player.PlaybackMode
import app.flixgoplxy.player.StreamDecision
import org.junit.Assert.assertEquals
import org.junit.Test

class StreamDecisionTest {
    @Test fun directPlay() {
        assertEquals("Direct play", StreamDecision.video(PlaybackMode.DIRECT, "hevc", "video/hevc", 60000, 0))
        assertEquals("Direct play", StreamDecision.audio(PlaybackMode.DIRECT, "truehd", null))
    }

    @Test fun audioConverted_videoCopied() {
        assertEquals("Direct stream", StreamDecision.video(PlaybackMode.CONVERT_AUDIO, "hevc", "video/hevc", 60000, 0))
        assertEquals("Transcode (TRUEHD → EAC3)", StreamDecision.audio(PlaybackMode.CONVERT_AUDIO, "truehd", "audio/eac3"))
        assertEquals("Transcode (DTS → AC3)", StreamDecision.audio(PlaybackMode.CONVERT_ALL, "dca", "audio/ac3"))
    }

    @Test fun keptAudio_isDirectStream() {
        assertEquals("Direct stream", StreamDecision.audio(PlaybackMode.CONVERT_ALL, "eac3", "audio/eac3-joc"))
    }

    @Test fun qualitySetting() {
        assertEquals("Transcode", StreamDecision.video(PlaybackMode.USER_QUALITY, "h264", "video/avc", 20000, 8000))
        assertEquals("Direct stream", StreamDecision.video(PlaybackMode.USER_QUALITY, "h264", "video/avc", 6000, 8000))
        assertEquals("Transcode", StreamDecision.video(PlaybackMode.USER_QUALITY, "hevc", "video/avc", 6000, 8000))
        assertEquals("Transcode", StreamDecision.video(PlaybackMode.CONVERT_ALL, "vc1", "video/avc", 20000, 0))
    }
}
