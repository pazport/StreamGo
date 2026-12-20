package app.flixgoplxy.player

import android.app.Activity
import android.os.Build
import app.flixgoplxy.data.Diagnostics
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Switches the TV's refresh rate to suit the video (24 fps films at 23.976/24 Hz rather than
 * 60 Hz), so every frame is shown for the same time: no judder. Fire TV and most Android TV
 * devices follow the app's preferred display mode (on Fire TV when "Match Original Frame Rate"
 * is on in Display settings). The choice lasts while the player is open.
 */
object FrameRateMatch {

    /** A display mode: [id] for the window, its size and refresh rate. */
    data class Mode(val id: Int, val width: Int, val height: Int, val refresh: Float)

    /**
     * The mode to use for video at [fps], among [modes] the same size as [current]: one whose
     * refresh rate is a whole multiple of the frame rate. Films (about 24 fps) go to 24 Hz;
     * anything faster to 50 Hz or more (25 fps -> 50 Hz), since low refresh rates flicker on
     * some TVs. The closest match wins. Null when the current mode already fits, or nothing does.
     */
    fun pick(modes: List<Mode>, current: Mode, fps: Float): Mode? {
        if (fps < 10f || fps > 121f) return null
        if (fits(current.refresh, fps) && (fps < 24.5f || current.refresh >= 47f)) return null
        return modes
            .filter { it.width == current.width && it.height == current.height && fits(it.refresh, fps) }
            .filter { fps < 24.5f || it.refresh >= 47f }
            .minWithOrNull(compareBy<Mode>({ (it.refresh / fps).roundToInt() }, { abs(it.refresh - fps * (it.refresh / fps).roundToInt()) }))
    }

    /** [refresh] shows each frame at [fps] for a whole number of refreshes. */
    fun fits(refresh: Float, fps: Float): Boolean {
        val k = (refresh / fps).roundToInt()
        if (k < 1) return false
        // Within 0.05%: 60 Hz is not 2 × 29.97, and 24 Hz is not 23.976 (both drop a frame now and then).
        return abs(refresh - k * fps) < 0.0005f * refresh
    }

    /** Asks for the mode that suits [fps]; nothing on older Android or when none fits. */
    fun apply(activity: Activity, fps: Float) {
        if (Build.VERSION.SDK_INT < 23 || fps <= 0f) return
        runCatching {
            @Suppress("DEPRECATION")
            val display = activity.windowManager.defaultDisplay
            val cur = display.mode
            val current = Mode(cur.modeId, cur.physicalWidth, cur.physicalHeight, cur.refreshRate)
            val modes = display.supportedModes.map { Mode(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }
            val best = pick(modes, current, fps) ?: return
            val attrs = activity.window.attributes
            if (attrs.preferredDisplayModeId == best.id) return
            attrs.preferredDisplayModeId = best.id
            activity.window.attributes = attrs
            Diagnostics.record("Frame rate", "%.3f fps video: display %.3f Hz -> %.3f Hz".format(java.util.Locale.US, fps, current.refresh, best.refresh))
        }
    }
}
