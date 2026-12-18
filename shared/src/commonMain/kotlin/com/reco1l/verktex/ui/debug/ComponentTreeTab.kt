package com.reco1l.verktex.ui.debug

import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Icon
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.container.ClickableContainer
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.RecyclableComponent
import com.reco1l.verktex.ui.container.RecyclerContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.control.TextInput
import com.reco1l.verktex.ui.iconButton
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.spans
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.themed

/**
 * The component tree of the [DebugTools], with a picker, above the inspector of the selected component.
 */
internal class ComponentTreeTab(private val tools: DebugTools) : LinearContainer() {

    /**
     * A row of the tree: a component, how deep it is and, for a root, its name. Kept for a component while it's
     * in the tree, so the list's rows stay bound to it.
     */
    class Node(val component: Component) {
        var depth = 0
        var rootName: String? = null
        var childCount = 0
    }

    private val pickButton: IconButton

    private val filterInput = TextInput()

    private val tree = RecyclerContainer<Node, Row>(32)

    private val inspector = PropertiesPane()

    private var nodes = HashMap<Component, Node>()

    private val expanded = HashSet<Component>()

    private var rows = emptyList<Node>()

    private var revealPending = false


    init {
        orientation = Orientation.Vertical
        width = fill()
        height = fill()
        spacing = 6f.dip

        +LinearContainer().apply {
            orientation = Orientation.Horizontal
            width = fill()
            spacing = 4f.dip

            pickButton = iconButton {
                icon = FAIcon.Crosshairs
                variant = Button.Variant.Surface
                density = Button.Density.Small
                onActionUp = { tools.isPicking = !tools.isPicking }
            }

            iconButton {
                icon = FAIcon.ArrowUp
                variant = Button.Variant.Surface
                density = Button.Density.Small
                // As osu!framework's "up one parent".
                onActionUp = { tools.selected?.parent?.let { tools.select(it) } }
            }

            iconButton {
                icon = FAIcon.ArrowsRotate
                variant = Button.Variant.Surface
                density = Button.Density.Small
                onActionUp = { refresh() }
            }

            iconButton {
                icon = FAIcon.Minus
                variant = Button.Variant.Surface
                density = Button.Density.Small
                // Collapses everything but the roots.
                onActionUp = {
                    expanded.clear()
                    refresh()
                }
            }

            +filterInput.apply {
                width = fill()
                // As tall as the buttons beside it.
                height = themed { buttonStyle[Button.Density.Small].height }
                padding = Padding(8f.dip, 0f.dip)
                fontSize = debugTheme.typography.smallCaption.size
                leadingIcon = faSolidIcon(FAIcon.MagnifyingGlass)
                placeholder = "Filter by type"
                onValueChange = { refresh() }
            }
        }

        +tree.apply {
            width = fill()
            height = fill()
            clipping = ClipMode.Bounds
            background = Background.Color(themed { palette.inset.alpha(1f) })
            onCreateComponent = { Row() }
        }

        +inspector
    }


    /**
     * The component of the row under the mouse, outlined on the window as the selected one is.
     */
    val hoveredComponent: Component?
        get() = if (isVisible) tree.boundComponents.values.firstOrNull { it.isHovered }?.boundData?.component else null

    fun onPickingChanged(isPicking: Boolean) {
        pickButton.isSelected = isPicking
    }

    fun onSelected(component: Component?, reveal: Boolean) {
        if (component != null && reveal) {
            // Its ancestors are expanded, so its row is in the tree.
            var parent = component.parent
            while (parent != null) {
                expanded.add(parent)
                parent = parent.parent
            }
            revealPending = true
        }
        refresh()
    }

    /**
     * Reads the tree and the selected component's properties again.
     */
    fun refresh() {
        rebuildRows()
        updateInspector()

        if (revealPending) {
            revealPending = false
            val node = tools.selected?.let { nodes[it] } ?: return
            val position = tree.positionOf(node) ?: return
            tree.scrollY = (position - tree.bounds.height / 2f).coerceIn(0f, tree.maxScrollY.coerceAtLeast(0f))
        }
    }

    private fun rebuildRows() {
        val filter = filterInput.value.trim()
        val visited = HashMap<Component, Node>(nodes.size)
        val newRows = ArrayList<Node>()

        fun visit(component: Component, depth: Int, rootName: String?) {
            val children = tools.childrenOf(component)
            val node = nodes[component] ?: Node(component)
            node.depth = depth
            node.rootName = rootName
            node.childCount = children.size
            visited[component] = node

            if (filter.isEmpty()) {
                newRows += node
                if (component in expanded) {
                    for (child in children) visit(child, depth + 1, null)
                }
            } else {
                // Every match, wherever it is in the tree.
                if (typeName(component).contains(filter, ignoreCase = true)) newRows += node
                for (child in children) visit(child, depth + 1, null)
            }
        }

        for ((name, root) in tools.roots()) {
            visit(root, 0, name)
        }

        nodes = visited
        expanded.retainAll(visited.keys)

        if (newRows.size != rows.size || newRows.indices.any { newRows[it] !== rows[it] }) {
            rows = newRows
            tree.data = newRows
        } else {
            for (row in tree.boundComponents.values) row.update()
        }
    }

    private fun updateInspector() {
        val selected = tools.selected

        if (selected == null) {
            inspector.show("Nothing selected", null)
            return
        }

        val title = typeName(selected) + if (tools.isAttached(selected)) "" else " (detached)"
        inspector.show(title, DebugProperties().also { selected.describe(it) })
    }

    private fun toggleExpanded(node: Node) {
        if (!expanded.remove(node.component)) expanded += node.component
        refresh()
    }


    /**
     * A row of the tree: a chevron expanding the component, then its type, its size and whether it's hidden.
     */
    inner class Row : RecyclableComponent<Node>() {

        override val isRecyclable = true

        val isHovered: Boolean
            get() = isBound && (selectArea.interaction.isHovered || chevron.interaction.isHovered)

        private val selectArea = ClickableContainer()

        private val chevron = ClickableContainer()

        private val chevronIcon = Icon(FAIcon.ChevronRight)

        private val label = Text()


        init {
            width = fill()
            height = ROW_HEIGHT.dip

            +selectArea.apply {
                width = fill()
                height = fill()
                onActionUp = { boundData?.let { tools.select(it.component, reveal = false) } }
            }

            +chevron.apply {
                width = ROW_HEIGHT.dip
                height = fill()
                onActionUp = { boundData?.let { toggleExpanded(it) } }

                +chevronIcon.apply {
                    anchor = Anchor.Center
                    origin = Anchor.Center
                    iconSize = 9f.dip
                    color = themed { palette.contentMuted }
                }
            }

            +label.apply {
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                fontSettings = debugTheme.typography.smallCaption
                maxLines = 1
                wrapText = false
            }
        }


        override fun onBind(data: Node) = update()

        fun update() {
            val node = boundData ?: return
            val component = node.component
            val indent = node.depth * INDENT

            chevron.x = indent.dip
            chevron.isVisible = node.childCount > 0
            chevronIcon.iconCode = if (component in expanded) FAIcon.ChevronDown else FAIcon.ChevronRight
            label.x = (indent + ROW_HEIGHT).dip

            val palette = Verktex.theme.palette
            background = if (component === tools.selected) Background.Color(palette.accent.alpha(0.25f)) else Background.None

            label.spans {
                node.rootName?.let { root -> color(palette.contentMuted) { append("$root · ") } }
                color(if (component.isVisible) palette.contentPrimary else palette.contentSubtle) { append(typeName(component)) }
                color(palette.contentSubtle) {
                    append("  ${component.bounds.width.toInt()}x${component.bounds.height.toInt()}")
                    if (node.childCount > 0) append("  [${node.childCount}]")
                    if (!component.isVisible) append("  hidden")
                }
            }
        }

        override fun onRecycle() {
            background = Background.None
        }
    }


    companion object {
        private const val ROW_HEIGHT = 20f
        private const val INDENT = 12f

        fun typeName(component: Component) = component::class.simpleName ?: "anonymous"
    }
}


/**
 * The properties of a component, by section, as two columns: names and values, with a swatch for colors.
 */
internal class PropertiesPane : ScrollableContainer() {

    private val list = LinearContainer()

    // The rows by section and name, reused while the same properties are shown, so only their values change.
    private var shownKeys = emptyList<String>()
    private val valueTexts = ArrayList<Text>()


    init {
        width = fill()
        height = fill()
        scrollAxes = Axis.Y
        clipping = ClipMode.Bounds
        background = Background.Color(themed { palette.inset.alpha(1f) })

        +list.apply {
            orientation = LinearContainer.Orientation.Vertical
            width = fill()
            padding = Padding(6f.dip)
            spacing = 1f.dip
        }
    }


    fun show(title: String, properties: DebugProperties?) {
        val keys = buildList {
            add("title")
            properties?.sections?.forEach { section ->
                add("# ${section.name}")
                section.entries.forEach { add("${section.name}/${it.name}") }
            }
        }

        if (keys != shownKeys) {
            shownKeys = keys
            rebuild(title, properties)
            return
        }

        (list[0] as Text).text = title
        var index = 0
        properties?.sections?.forEach { section ->
            section.entries.forEach { entry -> setValue(valueTexts[index++], entry) }
        }
    }

    private fun rebuild(title: String, properties: DebugProperties?) {
        list.clearChildren()
        valueTexts.clear()

        val palette = Verktex.theme.palette

        list += Text().apply {
            text = title
            fontSettings = debugTheme.typography.smallBody
            color = palette.accent
        }

        properties?.sections?.forEach { section ->
            list += Text().apply {
                text = section.name.uppercase()
                fontSettings = debugTheme.typography.smallCaption
                color = palette.contentMuted
                padding = Padding(0f.px, 6f.dip, 0f.px, 2f.dip)
            }

            for (entry in section.entries) {
                list += LinearContainer().apply {
                    orientation = LinearContainer.Orientation.Horizontal
                    width = fill()

                    +Text().apply {
                        text = entry.name
                        width = NAME_WIDTH.dip
                        fontSettings = debugTheme.typography.smallCaption
                        color = palette.contentTertiary
                        maxLines = 1
                    }

                    +Text().apply {
                        width = fill()
                        fontSettings = debugTheme.typography.smallCaption
                        color = palette.contentPrimary
                        setValue(this, entry)
                        valueTexts += this
                    }
                }
            }
        }
    }

    private fun setValue(text: Text, entry: DebugProperties.Entry) {
        val swatch = entry.color
        if (swatch == null) {
            text.text = entry.value
        } else {
            text.spans {
                color(swatch.rgb) { append("■ ") }
                append(entry.value)
            }
        }
    }

    private companion object {
        const val NAME_WIDTH = 120f
    }
}
