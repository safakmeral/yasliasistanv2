package tr.yasliasistan.core.action

import tr.yasliasistan.core.screen.Bounds

/**
 * Outline of the thing the user should press: it follows the thing itself. A row or a long text gets a
 * rounded frame around all of it, a small square icon a circle. [area] is the part of the screen where
 * marks may be drawn (without the phone's own bars), so a frame never reaches onto the back button.
 */
data class MarkShape(val box: Bounds, val radius: Int) {
    companion object {
        fun of(target: Bounds, area: Bounds, pad: Int, corner: Int, minSize: Int): MarkShape? {
            val growX = maxOf(pad, (minSize - target.width) / 2)
            val growY = maxOf(pad, (minSize - target.height) / 2)
            var b = Bounds(target.left - growX, target.top - growY, target.right + growX, target.bottom + growY)
            val icon = target.width < target.height * 3 / 2 && target.height < target.width * 3 / 2 && maxOf(target.width, target.height) < area.width / 3
            if (icon) {
                val half = maxOf(b.width, b.height) / 2
                b = Bounds(b.centerX - half, b.centerY - half, b.centerX + half, b.centerY + half)
            }
            val seen = Bounds(maxOf(b.left, area.left), maxOf(b.top, area.top), minOf(b.right, area.right), minOf(b.bottom, area.bottom))
            if (seen.isEmpty) return null
            val half = minOf(seen.width, seen.height) / 2
            return MarkShape(seen, if (icon) half else minOf(corner, half))
        }
    }
}
