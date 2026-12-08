package com.sameerasw.essentials.island.state

enum class CameraAnchor { Center, Start, End }

/**
 * How the physical display cutout is shaped on this device.
 *
 * [Auto] means "classify from the real cutout", the remaining values force a family so the island
 * can hug notches whose bounding rect lies about their real outline (waterdrop vs capsule etc).
 */
enum class NotchShape {
    Auto,
    PunchHole,
    Waterdrop,
    Pill,
    WideNotch,
    ;

    /** Shape actually used for drawing, never [Auto]. */
    fun resolve(detected: NotchShape): NotchShape = when {
        this != Auto -> this
        detected != Auto -> detected
        else -> PunchHole
    }

    val id: String
        get() = when (this) {
            Auto -> ID_AUTO
            PunchHole -> ID_PUNCH_HOLE
            Waterdrop -> ID_WATERDROP
            Pill -> ID_PILL
            WideNotch -> ID_WIDE
        }

    companion object {
        const val ID_AUTO = "auto"
        const val ID_PUNCH_HOLE = "punch_hole"
        const val ID_WATERDROP = "waterdrop"
        const val ID_PILL = "pill"
        const val ID_WIDE = "wide_notch"

        val presets: List<NotchShape> = listOf(Auto, PunchHole, Waterdrop, Pill, WideNotch)

        fun fromId(id: String?): NotchShape = when (id) {
            ID_PUNCH_HOLE -> PunchHole
            ID_WATERDROP -> Waterdrop
            ID_PILL -> Pill
            ID_WIDE -> WideNotch
            else -> Auto
        }

        /**
         * Classifies a cutout bounding rect (pixels) into a notch family.
         * The thresholds come from the aspect ratios the common OEM cutouts fall into:
         * punch holes are ~1:1, waterdrops are narrow U shapes (~1.5:1), pills sit around 2:1 and
         * iPhone style capsules are 3:1 and wider.
         */
        fun classify(width: Float, height: Float): NotchShape {
            if (width <= 0f || height <= 0f) return PunchHole
            val aspect = width / height
            return when {
                aspect < 1.3f -> PunchHole
                aspect < 1.9f -> Waterdrop
                aspect < 2.8f -> Pill
                else -> WideNotch
            }
        }
    }
}

data class CameraGeometry(
    val centerX: Float,
    val centerY: Float,
    val radius: Float,
    val gap: Float,
    val screenWidth: Int,
    val screenHeight: Int,
    val anchor: CameraAnchor = CameraAnchor.Center,
    val verticalGap: Float = gap,
    val hasCamera: Boolean = true,
    val contentGap: Float = gap,
    val slotEnabled: Boolean = true,
    /** Real cutout footprint on the horizontal axis, in pixels (a circle uses the same value as its diameter). */
    val notchWidth: Float = radius * 2f,
    /** Real cutout footprint on the vertical axis, in pixels. */
    val notchHeight: Float = radius * 2f,
    /** Corner radius the island silhouette should use at the top edge so it reads as part of the notch. */
    val notchCorner: Float = radius,
    val notchShape: NotchShape = NotchShape.PunchHole,
) {
    val hasSlot: Boolean get() = hasCamera && slotEnabled
    val diameter: Float get() = notchHeight
    val compactHeight: Float get() = diameter + verticalGap * 2f
    val surfaceTop: Float get() = (centerY - notchHeight / 2f - verticalGap).coerceAtLeast(0f)
    val edgeInset: Float get() = compactHeight * 0.15f * (if (verticalGap > 0f) contentGap / verticalGap else 1f)
    val contentSize: Float get() = (diameter + (verticalGap - contentGap) * 2f).coerceAtLeast(diameter * 0.5f)
    val cameraSlotWidth: Float get() = if (hasSlot) notchWidth + gap * 2f else 0f

    /** The island never draws narrower than the notch it has to cover. */
    val minSurfaceWidth: Float get() = if (hasSlot) notchWidth + gap * 2f else 0f
}
