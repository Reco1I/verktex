package com.reco1l.verktex.ui.debug

import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.fonts.Font
import com.reco1l.verktex.fonts.Fonts
import com.reco1l.verktex.graphics.GPUResource
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.math.toFixed
import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.texture.Textures
import com.reco1l.verktex.ui.Canvas
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.container.ClickableContainer
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.spans
import com.reco1l.verktex.ui.themed
import kotlin.math.min

/**
 * How many components draw from each texture, see [Component.collectDrawnTextures]: each component of the trees
 * of [roots] (their children given by [childrenOf]) counts once for every texture it draws from.
 */
internal fun countTextureUsers(roots: Iterable<Component>, childrenOf: (Component) -> List<Component>): Map<Texture, Int> {
    val counts = HashMap<Texture, Int>()
    val drawn = HashSet<Texture>()

    fun visit(component: Component) {
        drawn.clear()
        component.collectDrawnTextures(drawn)
        for (texture in drawn) counts[texture] = (counts[texture] ?: 0) + 1
        for (child in childrenOf(component)) visit(child)
    }

    for (root in roots) visit(root)
    return counts
}

/**
 * The textures of the [DebugTools]: the atlases and standalone textures of every texture store, and the pages of
 * the fonts, with how full they are and how many components draw from them. The selected one is shown below the
 * list with its regions outlined; pressing a region tells what it is.
 */
internal class TextureAtlasTab(private val tools: DebugTools) : LinearContainer() {

    /**
     * A texture listed, under the [group] of its store or font, with the key of each region when it's a store's.
     */
    class Entry(val texture: Texture, val group: String, val name: String, val keys: Map<TextureReference, String>)

    private val list = LinearContainer()

    private val preview = AtlasPreview()

    private val info = Text()

    private var entries = emptyList<Entry>()

    private val rows = HashMap<Texture, Text>()

    private var selectedEntry: Entry? = null

    private var selectedReference: TextureReference? = null


    init {
        orientation = Orientation.Vertical
        width = fill()
        height = fill()
        spacing = 6f.dip

        +ScrollableContainer().apply {
            width = fill()
            height = fill()
            scrollAxes = Axis.Y
            clipping = ClipMode.Bounds
            background = Background.Color(themed { palette.inset.alpha(1f) })

            +list.apply {
                orientation = Orientation.Vertical
                width = fill()
                padding = Padding(4f.dip)
                spacing = 1f.dip
            }
        }

        +LinearContainer().apply {
            orientation = Orientation.Vertical
            width = fill()
            height = fill()
            spacing = 4f.dip
            padding = Padding(6f.dip)
            background = Background.Color(themed { palette.inset.alpha(1f) })

            +preview
            +info.apply {
                width = fill()
                fontSettings = debugTheme.typography.smallCaption
                color = Verktex.theme.palette.contentSecondary
            }
        }
    }


    /**
     * Reads the textures and their users again.
     */
    fun refresh() {
        val newEntries = collectEntries()
        val users = countTextureUsers(
            tools.roots().filter { it.first != "Scene (behind)" }.map { it.second },
            tools::childrenOf,
        )

        if (newEntries.map { it.texture } != entries.map { it.texture }) {
            rebuildList(newEntries)
        }
        entries = newEntries

        // A texture gone since (its store unloaded) is deselected.
        val selected = selectedEntry?.let { old -> newEntries.find { it.texture === old.texture } }
        if (selected == null) selectedReference = null
        selectedEntry = selected

        val palette = Verktex.theme.palette
        for (entry in newEntries) {
            val row = rows[entry.texture] ?: continue
            val regions = entry.texture.regionSnapshot()
            val area = entry.texture.width * entry.texture.height
            val used = regions.values.sumOf { (it.width * it.height).toDouble() }.toFloat()

            row.spans {
                color(if (entry === selected) palette.accent else palette.contentPrimary) { append(entry.name) }
                color(palette.contentSubtle) {
                    append("  ${entry.texture.width.toInt()}x${entry.texture.height.toInt()}")
                    append("  ${regions.size} reg.")
                    append("  ${if (area > 0f) (used / area * 100f).toFixed(0) else "0"}%")
                    append("  ${users[entry.texture] ?: 0} users")
                    if (entry.texture.state == GPUResource.State.Unloaded) append("  unloaded")
                }
            }
            (row.parent as? ClickableContainer)?.background =
                if (entry === selected) Background.Color(palette.accent.alpha(0.25f)) else Background.None
        }

        updateInfo(users)
    }

    private fun collectEntries(): List<Entry> = buildList {
        for (store in Textures.allStores()) {
            val snapshot = store.snapshot()
            val group = "Store: ${store.name}"
            snapshot.atlases.forEachIndexed { index, atlas -> add(Entry(atlas, group, "Atlas ${index + 1}", snapshot.keys)) }
            snapshot.standaloneTextures.forEach { texture ->
                val key = snapshot.keys.entries.find { it.key.region?.texture === texture }?.value
                add(Entry(texture, group, key ?: "Standalone", snapshot.keys))
            }
        }

        for ((key, family) in Fonts.families().entries.sortedBy { it.key }) {
            for (font in family.loadedFonts()) {
                val descriptor = font.descriptor
                val style = if (descriptor.style == Font.Style.Normal) "" else " ${descriptor.style.name.lowercase()}"
                val name = "${descriptor.size.toPixels().toFixed(0)}px ${descriptor.weight.value}$style"
                font.pages.forEachIndexed { index, page -> add(Entry(page, "Font: $key", "$name p${index + 1}", emptyMap())) }
                for (effectFont in font.effectFonts()) {
                    effectFont.pages.forEachIndexed { index, page -> add(Entry(page, "Font: $key", "$name effect p${index + 1}", emptyMap())) }
                }
            }
        }
    }

    private fun rebuildList(newEntries: List<Entry>) {
        list.clearChildren()
        rows.clear()

        var group: String? = null
        for (entry in newEntries) {
            if (entry.group != group) {
                group = entry.group
                list += Text().apply {
                    text = entry.group
                    fontSettings = debugTheme.typography.smallCaption
                    color = Verktex.theme.palette.contentMuted
                    padding = Padding(2f.dip, 6f.dip, 2f.dip, 2f.dip)
                }
            }

            list += ClickableContainer().apply {
                width = fill()
                padding = Padding(6f.dip, 2f.dip)
                onActionUp = {
                    selectedEntry = entry
                    selectedReference = null
                    refresh()
                }

                +Text().apply {
                    fontSettings = debugTheme.typography.smallCaption
                    maxLines = 1
                    wrapText = false
                    rows[entry.texture] = this
                }
            }
        }

        if (newEntries.isEmpty()) {
            list += Text().apply {
                text = "No textures"
                fontSettings = debugTheme.typography.smallCaption
                color = Verktex.theme.palette.contentMuted
            }
        }
    }

    private fun updateInfo(users: Map<Texture, Int>) {
        val entry = selectedEntry
        preview.entry = entry

        if (entry == null) {
            info.text = "Select a texture to see its regions"
            return
        }

        val texture = entry.texture
        val reference = selectedReference
        val region = reference?.region?.takeIf { it.texture === texture }

        info.text = buildString {
            append("${entry.group} · ${entry.name}\n")
            append("${texture.width.toInt()}x${texture.height.toInt()}, ${texture.regionSnapshot().size} regions, ")
            append("${users[texture] ?: 0} components drawing it, ${texture.state.name.lowercase()}, gutter ${texture.regionPadding}px")

            if (reference != null && region != null) {
                append("\n")
                append(entry.keys[reference] ?: "Region")
                append(": ${region.x.toInt()}, ${region.y.toInt()}  ${region.width.toInt()}x${region.height.toInt()}")
                if (region.density != 1f) append(" @${region.density.toFixed(2)}x")
            } else {
                append("\nPress a region to see what it is")
            }
        }
    }


    /**
     * The selected texture fitted in its bounds over a checkerboard, its regions outlined.
     */
    private inner class AtlasPreview : Canvas() {

        var entry: Entry? = null
            set(value) {
                if (field?.texture !== value?.texture) whole = null
                field = value
            }

        // The whole texture, to draw it with.
        private var whole: Texture.Region? = null

        // Where the texture was drawn last, in local space: x, y, width, height.
        private var drawn = Vec4.Zero


        init {
            width = fill()
            height = fill()
        }


        override fun onDraw(renderer: Renderer) {
            val texture = entry?.texture ?: return
            if (texture.width <= 0f || texture.height <= 0f) return

            val scale = min(bounds.width / texture.width, bounds.height / texture.height)
            val width = texture.width * scale
            val height = texture.height * scale
            val left = (bounds.width - width) / 2f
            val top = (bounds.height - height) / 2f
            drawn = Vec4(left, top, width, height)

            drawCheckerboard(renderer, left, top, width, height)

            // A disposed texture (its store unloaded since the last refresh) would be created again by drawing it.
            if (texture.state == GPUResource.State.Loaded) {
                val region = whole ?: Texture.Region(texture, EmptySource, 0f, 0f, texture.width, texture.height).also { whole = it }
                renderer.drawTexture(region, left, top, width, height, color = Color4.White, uv = Vec4(0f, 0f, 1f, 1f))
            }

            val accent = Verktex.theme.palette.accent
            val outline = accent.alpha(0.5f)
            for ((reference, region) in texture.regionSnapshot()) {
                val isSelected = reference === selectedReference
                renderer.drawRect(
                    left + region.x * scale, top + region.y * scale,
                    region.width * scale, region.height * scale,
                    color = if (isSelected) accent.alpha(0.35f) else Color4.Transparent,
                    borderWidth = if (isSelected) 2f else 1f,
                    borderColor = if (isSelected) accent.alpha(1f) else outline,
                )
            }
        }

        private fun drawCheckerboard(renderer: Renderer, left: Float, top: Float, width: Float, height: Float) {
            renderer.drawRect(left, top, width, height, color = Color4(0.2f, 0.2f, 0.22f, 1f))

            val cell = CHECKER_CELL.dip.toPixels()
            val light = Color4(0.28f, 0.28f, 0.3f, 1f)
            var row = 0
            var y = 0f
            while (y < height) {
                var x = if (row % 2 == 0) 0f else cell
                while (x < width) {
                    renderer.drawRect(left + x, top + y, min(cell, width - x), min(cell, height - y), color = light)
                    x += cell * 2f
                }
                y += cell
                row++
            }
        }

        override fun onInputEvent(event: InputEvent): Boolean {
            if (event is PointerEvent && event.action == PointerEvent.Action.Down) {
                val texture = entry?.texture ?: return false
                val local = toLocalSpaceFromScene(event.x, event.y)
                val scale = drawn.z / texture.width
                if (scale <= 0f) return true

                val x = (local.x - drawn.x) / scale
                val y = (local.y - drawn.y) / scale
                selectedReference = texture.regionSnapshot().entries
                    .find { (_, it) -> x >= it.x && y >= it.y && x < it.x + it.width && y < it.y + it.height }?.key
                refresh()
                return true
            }
            return super.onInputEvent(event)
        }
    }

    private object EmptySource : Texture.Source {
        override val width = 0f
        override val height = 0f
        override fun writePixels(target: Texture.PixelTarget, x: Int, y: Int) = Unit
    }

    private companion object {
        const val CHECKER_CELL = 8f
    }
}
