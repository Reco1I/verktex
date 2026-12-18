package com.reco1l.verktex.ui.debug

import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.math.toFixed

/**
 * The properties a component shows in the debug tools' inspector, in sections, filled by
 * [com.reco1l.verktex.ui.Component.describe]. Values are formatted as they're added, see [format].
 */
class DebugProperties {

    /**
     * A property: its [name], its [value] as text and, for a color, the [color] shown next to it.
     */
    class Entry(val name: String, val value: String, val color: Color4? = null)

    /**
     * A named group of properties, e.g. the layout or the text of a component.
     */
    class Section(val name: String) {
        val entries = mutableListOf<Entry>()
    }

    /**
     * The sections in the order they were first added to.
     */
    val sections: List<Section>
        field = mutableListOf()

    private var current: Section? = null


    /**
     * Adds the properties [block] adds to the section named [name], made if there's none yet, so a subclass can
     * add its own to a section of its superclass.
     */
    inline fun section(name: String, block: DebugProperties.() -> Unit) {
        val previous = enterSection(name)
        try {
            block()
        } finally {
            exitSection(previous)
        }
    }

    @PublishedApi
    internal fun enterSection(name: String): Section? {
        val previous = current
        current = sections.find { it.name == name } ?: Section(name).also { sections += it }
        return previous
    }

    @PublishedApi
    internal fun exitSection(previous: Section?) {
        current = previous
    }

    /**
     * Adds a property to the current section, or to a "General" one outside of any.
     */
    fun add(name: String, value: Any?) {
        val section = current ?: sections.find { it.name == GENERAL } ?: Section(GENERAL).also { sections += it }
        val color = when (value) {
            is Color3 -> value.alpha(1f)
            is Color4 -> value
            else -> null
        }
        section.entries += Entry(name, format(value), color)
    }

    /**
     * Adds a text shown by the component, quoted, unlike a [String] given to [add], which is shown as it is.
     */
    fun text(name: String, value: CharSequence?) {
        add(name, value?.let { quote(it.toString()) })
    }

    /**
     * Adds an anchor point, by its name when it's one of [Anchor]'s.
     */
    fun anchor(name: String, value: Vec2) {
        add(name, if (value in Anchor.all) Anchor.getName(value) else format(value))
    }

    /**
     * The property of [name], for tests.
     */
    fun find(name: String): Entry? = sections.firstNotNullOfOrNull { section -> section.entries.find { it.name == name } }


    companion object {

        private const val GENERAL = "General"

        // Long texts are cut, the inspector shows a line for each property.
        private const val MAX_LENGTH = 120

        /**
         * Formats a value compactly for the inspector: numbers with two decimals, vectors and colors by their
         * components, dimensions by their unit.
         */
        fun format(value: Any?): String = when (value) {
            null -> "null"
            is String -> value
            is CharSequence -> quote(value.toString())
            is Float -> value.toFixed(2)
            is Double -> value.toFixed(2)
            is Vec2 -> "${value.x.toFixed(2)}, ${value.y.toFixed(2)}"
            is Vec4 -> "${value.x.toFixed(2)}, ${value.y.toFixed(2)}, ${value.z.toFixed(2)}, ${value.w.toFixed(2)}"
            is Color3 -> "#" + hex(value.toHex(), 6)
            is Color4 -> "#" + hex(value.toHex() and 0xFFFFFF, 6) + " " + (value.alpha * 100f).toFixed(0) + "%"
            is Dimension -> formatDimension(value)
            is Padding -> formatPadding(value)
            is CornerRadius -> formatRadius(value)
            is Background -> value::class.simpleName ?: "Background"
            is Enum<*> -> value.name
            is com.reco1l.verktex.fonts.Font.Weight -> value.value.toString()
            else -> value.toString().let { if (it.length > MAX_LENGTH) it.take(MAX_LENGTH) + "…" else it }
        }

        internal fun quote(text: String): String {
            val line = text.replace("\n", "⏎")
            return "\"" + (if (line.length > MAX_LENGTH) line.take(MAX_LENGTH) + "…" else line) + "\""
        }

        private fun hex(value: Int, digits: Int) = value.toString(16).uppercase().padStart(digits, '0')

        private fun formatDimension(value: Dimension): String = when (value) {
            is Dimension.Fixed.Pixels -> value.value.toFixed(2) + "px"
            is Dimension.Fixed.DensityIndependentPixels -> value.value.toFixed(2) + "dip"
            is Dimension.Fixed.Themed -> value.toPixels().toFixed(2) + "px (themed)"
            is Dimension.AvailableSizeFraction -> if (value.factor == 1f) "fill()" else "fill(${value.factor.toFixed(2)})"
            is Dimension.ContentSizeFraction -> if (value.factor == 1f) "wrap()" else "wrap(${value.factor.toFixed(2)})"
        }

        private fun formatPadding(value: Padding): String {
            val sides = listOf(value.left, value.top, value.right, value.bottom)
            return if (sides.distinct().size == 1) formatDimension(sides[0]) else sides.joinToString(", ") { formatDimension(it) }
        }

        private fun formatRadius(value: CornerRadius): String {
            val corners = listOf(value.topLeft, value.topRight, value.bottomRight, value.bottomLeft)
            return if (corners.distinct().size == 1) formatDimension(corners[0]) else corners.joinToString(", ") { formatDimension(it) }
        }
    }
}
