package ua.knyhochyt.reader.ui.reader

import ua.knyhochyt.reader.data.local.AppPreferences

enum class ReaderTapAction {
    IGNORED_DEAD_ZONE,
    PREV_PAGE,
    NEXT_PAGE,
    TOGGLE_MENU,
}

/**
 * Pure tap-zone & customizable horizontal edge dead-zone policy for [ReaderScreen].
 *
 * - `deadZonePercent` is strictly clamped to `[0, 40]` per side.
 * - When `deadZonePercent == 0`, no horizontal dead zone is applied.
 * - Otherwise, taps within `[0, deadZone%]` on the left edge and `[100% - deadZone%, 100%]`
 *   on the right edge are ignored.
 */
object ReaderTapZonePolicy {

    const val MIN_DEAD_ZONE_PERCENT: Int = AppPreferences.MIN_TAP_DEAD_ZONE_PERCENT
    const val MAX_DEAD_ZONE_PERCENT: Int = AppPreferences.MAX_TAP_DEAD_ZONE_PERCENT
    const val DEFAULT_DEAD_ZONE_PERCENT: Int = AppPreferences.DEFAULT_TAP_DEAD_ZONE_PERCENT

    fun clampDeadZonePercent(percent: Int): Int =
        percent.coerceIn(MIN_DEAD_ZONE_PERCENT, MAX_DEAD_ZONE_PERCENT)

    fun isInHorizontalDeadZone(
        tapX: Float,
        width: Float,
        deadZonePercent: Int,
    ): Boolean {
        if (width <= 0f) return false
        val clamped = clampDeadZonePercent(deadZonePercent)
        if (clamped == 0) return false
        val edgeWidthPx = width * (clamped / 100f)
        return tapX <= edgeWidthPx || tapX >= width - edgeWidthPx
    }

    fun resolveTapAction(
        tapX: Float,
        width: Float,
        deadZonePercent: Int,
        tapToTurnEnabled: Boolean,
        invertTapZones: Boolean,
    ): ReaderTapAction {
        if (width <= 0f) return ReaderTapAction.IGNORED_DEAD_ZONE
        if (isInHorizontalDeadZone(tapX = tapX, width = width, deadZonePercent = deadZonePercent)) {
            return ReaderTapAction.IGNORED_DEAD_ZONE
        }
        return when {
            tapX < width * 0.34f -> {
                if (!tapToTurnEnabled) {
                    ReaderTapAction.IGNORED_DEAD_ZONE
                } else if (invertTapZones) {
                    ReaderTapAction.NEXT_PAGE
                } else {
                    ReaderTapAction.PREV_PAGE
                }
            }

            tapX > width * 0.66f -> {
                if (!tapToTurnEnabled) {
                    ReaderTapAction.IGNORED_DEAD_ZONE
                } else if (invertTapZones) {
                    ReaderTapAction.PREV_PAGE
                } else {
                    ReaderTapAction.NEXT_PAGE
                }
            }

            else -> ReaderTapAction.TOGGLE_MENU
        }
    }
}
