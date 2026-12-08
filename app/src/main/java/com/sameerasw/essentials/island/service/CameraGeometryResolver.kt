package com.sameerasw.essentials.island.service

import android.content.Context
import android.content.res.Configuration
import android.graphics.Point
import android.graphics.RectF
import android.os.Build
import android.view.WindowManager
import com.sameerasw.essentials.data.repository.SettingsRepository
import com.sameerasw.essentials.island.state.CameraAnchor
import com.sameerasw.essentials.island.state.CameraGeometry
import com.sameerasw.essentials.island.state.NotchShape
import com.sameerasw.essentials.utils.DeviceUtils

object CameraGeometryResolver {
    fun resolve(context: Context, wm: WindowManager, settings: SettingsRepository): CameraGeometry {
        val density = context.resources.displayMetrics.density
        val (screenWidth, screenHeight) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val size = Point()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealSize(size)
            size.x to size.y
        }
        val sizeScale = settings.getIslandCameraSize()
        val slotEnabled = settings.isIslandCameraGapEnabled()
        val gap = settings.getIslandCutoutGap() * density
        val contentGap = settings.getIslandPaddingAround() * density
        val verticalGap = VERTICAL_GAP_DP * density
        val preset = settings.getIslandNotchShape()
        val manualWidth = settings.getIslandNotchWidth() * density
        val manualHeight = settings.getIslandNotchHeight() * density
        val manualCorner = settings.getIslandNotchCorner() * density
        val manualOffset = settings.getIslandNotchOffsetY() * density

        val manualInLandscape = settings.isIslandKeepOnLandscapeEnabled() &&
            context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        if (!manualInLandscape && settings.isIslandAutoDetectEnabled() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val rect = cutoutBounds(wm)
            if (rect != null) {
                val detected = NotchShape.classify(rect.width(), rect.height())
                val shape = preset.resolve(detected)
                // The camera size multiplier may grow the slot, but the island must always cover the
                // real cutout, otherwise a wide notch pokes out on both sides of the pill.
                val width = (manualWidth.takeIf { it > 0f } ?: (rect.width() * sizeScale).coerceAtLeast(rect.width()))
                val height = (manualHeight.takeIf { it > 0f } ?: (rect.height() * sizeScale).coerceAtLeast(rect.height()))
                return CameraGeometry(
                    centerX = rect.centerX(),
                    centerY = rect.centerY() + manualOffset,
                    radius = lensRadius(cutoutLensBounds(wm) ?: rect, density),
                    gap = gap,
                    contentGap = contentGap,
                    slotEnabled = slotEnabled,
                    verticalGap = verticalGap,
                    screenWidth = screenWidth,
                    screenHeight = screenHeight,
                    anchor = anchorFor(settings),
                    notchWidth = width,
                    notchHeight = height,
                    notchCorner = cornerFor(shape, width, height, manualCorner),
                    notchShape = shape,
                )
            }
        }

        val centerX = settings.getIslandCameraOffsetX() / 100f * screenWidth
        val radius = 16f * density * sizeScale
        val centerY = if (manualInLandscape) {
            settings.getIslandLandscapeTopSpacing() * density + verticalGap + radius
        } else {
            settings.getIslandCameraOffsetY() / 100f * screenHeight + manualOffset
        }
        val width = manualWidth.takeIf { it > 0f } ?: radius * 2f
        val height = manualHeight.takeIf { it > 0f } ?: radius * 2f
        val shape = preset.resolve(NotchShape.PunchHole)
        return CameraGeometry(
            centerX = centerX,
            centerY = centerY,
            radius = radius,
            gap = gap,
            contentGap = contentGap,
            slotEnabled = slotEnabled,
            verticalGap = verticalGap,
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            anchor = anchorFor(settings),
            hasCamera = !manualInLandscape,
            notchWidth = width,
            notchHeight = height,
            notchCorner = cornerFor(shape, width, height, manualCorner),
            notchShape = shape,
        )
    }

    /**
     * Corner radius for the island silhouette at the top edge. A waterdrop notch runs straight down
     * from the bezel, so the island has to continue those straight sides; round and capsule notches
     * are fully curved and the island simply keeps the stadium top it already had.
     */
    private fun cornerFor(shape: NotchShape, width: Float, height: Float, manualCorner: Float): Float = when {
        manualCorner >= 0f -> manualCorner.coerceAtMost(height / 2f)
        shape == NotchShape.Waterdrop -> 0f
        else -> height / 2f
    }

    fun detectShape(wm: WindowManager): NotchShape? {
        val rect = cutoutBounds(wm) ?: return null
        return NotchShape.classify(rect.width(), rect.height())
    }

    /** Footprint the system reports for the cutout: the region the island has to sit on. */
    fun cutoutBounds(wm: WindowManager): RectF? = displayCutoutBounds(wm)

    /** Tight path bounds of the sensor hole, used for the lens/visualiser radius only. */
    fun cutoutLensBounds(wm: WindowManager): RectF? {
        val loose = displayCutoutBounds(wm) ?: return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return loose
        val cutout = cutout(wm) ?: return loose
        val tight = RectF()
        try {
            cutout.cutoutPath?.computeBounds(tight, true)
        } catch (_: Exception) {
            tight.setEmpty()
        }
        return if (!tight.isEmpty && RectF(loose).apply { inset(-1f, -1f) }.contains(tight)) tight else loose
    }

    private fun cutout(wm: WindowManager): android.view.DisplayCutout? = try {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) null else wm.maximumWindowMetrics.windowInsets.displayCutout
    } catch (_: Exception) {
        null
    }

    private fun displayCutoutBounds(wm: WindowManager): RectF? {
        val cutout = cutout(wm) ?: return null
        val rect = cutout.boundingRects.let { rects -> rects.find { it.top == 0 } ?: rects.firstOrNull() } ?: return null
        return RectF(rect)
    }

    fun cutoutRadius(bounds: RectF, density: Float): Float =
        (minOf(bounds.width(), bounds.height()) / 2f).coerceAtLeast(6f * density)

    fun lensRadius(bounds: RectF, density: Float): Float {
        val radius = minOf(bounds.width(), bounds.height()) / 2f
        val trimmed = if (DeviceUtils.isGoogleDevice()) radius * PIXEL_LENS_RATIO else radius
        return trimmed.coerceAtLeast(6f * density)
    }

    private const val PIXEL_LENS_RATIO = 0.67f
    private const val VERTICAL_GAP_DP = 6f

    @Suppress("UNUSED_PARAMETER")
    private fun anchorFor(settings: SettingsRepository): CameraAnchor = when (settings.getIslandCameraPosition()) {
        SettingsRepository.ISLAND_CAMERA_POSITION_LEFT -> CameraAnchor.Start
        SettingsRepository.ISLAND_CAMERA_POSITION_RIGHT -> CameraAnchor.End
        else -> CameraAnchor.Center
    }
}
