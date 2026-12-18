package com.reco1l.verktex.ui.debug

import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.px
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.input.HoverEvent
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.Canvas
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.Theme
import com.reco1l.verktex.ui.control.TabSelector
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.iconButton
import com.reco1l.verktex.ui.icon
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.themed
import kotlin.math.max
import kotlin.math.min

/**
 * The flat theme of the debug tools, see [Theme.flat].
 */
internal val debugTheme: Theme by lazy { Theme.flat(Verktex.theme.palette) }

/**
 * Tools to look inside the running application, drawn over everything when [Verktex.isDebugToolsEnabled]: a card
 * at the right of the window, toggled by F12 or the handle at its left edge, with two tabs:
 *
 * - Components: the component tree, from the roots of the engine ([Verktex.debugRoots]). A component is selected
 *   from the tree or picked on the window, and the inspector shows its properties ([Component.describe]).
 * - Textures: the atlases and textures of every [com.reco1l.verktex.texture.TextureStore] and the glyph pages of
 *   the fonts, with their regions and how many components draw from them ([Component.collectDrawnTextures]).
 *
 * The card is flat, as the UI test browser, see [Theme.flat]. What it shows is read again a few times a second
 * while it's open, never while it's closed.
 */
class DebugTools internal constructor(

    /**
     * The roots of the trees shown, by name, see [Verktex.debugRoots]: a root named "Scene" is picked itself where
     * nothing of it is, one named "Scene (behind)" is neither picked nor counted as drawing.
     */
    internal val roots: () -> List<Pair<String, Component>> = Verktex::debugRoots,

) : Container() {

    private val highlight = Highlight()

    private val handle: IconButton

    private val card = Container()

    private val pickingAlert = Text()

    private val tabs = TabSelector()

    private val componentsTab = ComponentTreeTab(this)

    private val texturesTab = TextureAtlasTab(this)

    private var refreshTime = 0f

    // The pointer whose press picked a component, whose other events are kept from what's below.
    private var pickingPointer = -1

    /**
     * Whether the card is shown.
     */
    var isOpen = false
        private set

    /**
     * Whether the next press on the window picks the component under it instead of pressing it.
     */
    var isPicking = false
        set(value) {
            if (field == value) return
            field = value
            if (!value) hovered = null
            pickingAlert.isVisible = value
            componentsTab.onPickingChanged(value)
        }

    /**
     * The component the inspector shows, outlined on the window.
     */
    var selected: Component? = null
        private set

    // The component under the mouse while picking.
    internal var hovered: Component? = null

    // The card's size and position, in pixels: the user moves it by its title bar and sizes it by its corner. Until
    // then it's at the top right corner. It's shown within the window, whatever these are.
    private var isMoved = false
    private var cardX = 0f
    private var cardY = 0f
    private var cardWidth = CARD_WIDTH.dip.toPixels()
    private var cardHeight = CARD_HEIGHT.dip.toPixels()


    init {
        width = fill()
        height = fill()
        theme.override = debugTheme

        +highlight

        handle = iconButton {
            icon = FAIcon.Bug
            variant = Button.Variant.Surface
            density = Button.Density.Small
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            alpha = 0.5f
            onActionUp = { toggle() }
        }

        +card.apply {
            border = Border(1f.px, themed { palette.surfaceHigh.alpha(1f) })
            background = Background.Color(themed { palette.surface.alpha(0.97f) })
            // The presses and scrolls on the card never reach what's below it.
            isInterceptingInput = true
            isVisible = false

            +LinearContainer().apply {
                orientation = LinearContainer.Orientation.Vertical
                width = fill()
                height = fill()

                // Dragged to move the card, as osu!framework's tool windows.
                +DragArea(this@DebugTools) { dx, dy ->
                    detachFromCorner()
                    cardX += dx
                    cardY += dy
                }.apply {
                    width = fill()
                    padding = Padding(8f.dip, 2f.dip, 2f.dip, 2f.dip)
                    background = Background.Color(themed { palette.inset.alpha(1f) })

                    +LinearContainer().apply {
                        orientation = LinearContainer.Orientation.Horizontal
                        width = fill()
                        spacing = 6f.dip

                        icon {
                            iconCode = FAIcon.Bug
                            iconSize = 12f.dip
                            color = themed { palette.accent }
                            anchor = Anchor.CenterLeft
                            origin = Anchor.CenterLeft
                        }
                        text {
                            text = "Debug tools"
                            fontSettings = debugTheme.typography.smallCaption
                            color = themed { palette.accent }
                            anchor = Anchor.CenterLeft
                            origin = Anchor.CenterLeft
                        }
                        text {
                            text = "F12 to toggle"
                            width = fill()
                            fontSettings = debugTheme.typography.smallCaption
                            color = themed { palette.contentSubtle }
                            anchor = Anchor.CenterLeft
                            origin = Anchor.CenterLeft
                        }
                        iconButton {
                            icon = FAIcon.Xmark
                            variant = Button.Variant.Ghost
                            density = Button.Density.Small
                            onActionUp = { close() }
                        }
                    }
                }

                +LinearContainer().apply {
                    orientation = LinearContainer.Orientation.Vertical
                    width = fill()
                    height = fill()
                    padding = Padding(6f.dip)
                    spacing = 6f.dip

                    +tabs.apply {
                        width = fill()
                        addButton("Components") { showTab(componentsTab) }
                        addButton("Textures") { showTab(texturesTab) }
                        selectedTab = 0
                    }

                    +Container().apply {
                        width = fill()
                        height = fill()
                        clipping = ClipMode.Bounds

                        +componentsTab
                        +texturesTab.apply { isVisible = false }
                    }
                }
            }

            // Dragged to size the card.
            +DragArea(this@DebugTools) { dx, dy ->
                detachFromCorner()
                cardWidth += dx
                cardHeight += dy
            }.apply {
                width = 16f.dip
                height = 16f.dip
                anchor = Anchor.BottomRight
                origin = Anchor.BottomRight

                icon {
                    iconCode = FAIcon.UpRightAndDownLeftFromCenter
                    iconSize = 9f.dip
                    color = themed { palette.contentSubtle }
                    anchor = Anchor.Center
                    origin = Anchor.Center
                    rotationZ = 90f
                }
            }
        }

        // As osu!framework's "Waiting for target selection...".
        +pickingAlert.apply {
            text = "Press a component to pick it, Escape cancels"
            anchor = Anchor.TopCenter
            origin = Anchor.TopCenter
            y = 8f.dip
            padding = Padding(10f.dip, 4f.dip)
            fontSettings = debugTheme.typography.smallCaption
            color = themed { palette.accent }
            background = Background.Color(themed { palette.surface.alpha(0.97f) })
            isVisible = false
        }
    }


    /**
     * Shows the card if it's hidden, hides it otherwise.
     */
    fun toggle() = if (isOpen) close() else open()

    /**
     * Shows the card, with what's there now.
     */
    fun open() {
        if (isOpen) return
        isOpen = true
        card.isVisible = true
        handle.alpha = 1f
        refresh()
    }

    /**
     * Hides the card and stops picking. The selected component stays selected for the next time it shows.
     */
    fun close() {
        if (!isOpen) return
        isOpen = false
        isPicking = false
        card.isVisible = false
        handle.alpha = 0.5f
    }

    /**
     * Shows [component] in the inspector and outlines it, revealing it in the tree when [reveal] is true.
     */
    fun select(component: Component?, reveal: Boolean = true) {
        selected = component
        if (component != null && !isOpen) open()
        componentsTab.onSelected(component, reveal)
    }

    private fun showTab(tab: Component) {
        componentsTab.isVisible = tab === componentsTab
        texturesTab.isVisible = tab === texturesTab
        if (tab !== componentsTab) isPicking = false
        refresh()
    }

    private fun refresh() {
        refreshTime = 0f
        if (componentsTab.isVisible) componentsTab.refresh() else texturesTab.refresh()
    }

    // Places the card where it's shown now, to be moved or sized from there.
    private fun detachFromCorner() {
        if (isMoved) return
        val scene = card.toSceneSpace(0f, 0f)
        val position = toLocalSpaceFromScene(scene.x, scene.y)
        cardX = position.x
        cardY = position.y
        cardWidth = card.bounds.width
        cardHeight = card.bounds.height
        isMoved = true
    }

    // Keeps the card in the window, at its top right corner until it's moved or sized.
    private fun placeCard() {
        val areaWidth = bounds.width
        val areaHeight = bounds.height
        if (areaWidth <= 0f || areaHeight <= 0f) return

        val margin = if (isMoved) 0f else CARD_MARGIN.dip.toPixels()
        val minWidth = min(MIN_CARD_WIDTH.dip.toPixels(), areaWidth)
        val minHeight = min(MIN_CARD_HEIGHT.dip.toPixels(), areaHeight)
        val width = cardWidth.coerceIn(minWidth, max(minWidth, areaWidth - margin * 2f))
        val height = cardHeight.coerceIn(minHeight, max(minHeight, areaHeight - margin * 2f))

        card.width = width.px
        card.height = height.px

        if (isMoved) {
            cardX = cardX.coerceIn(0f, max(0f, areaWidth - width))
            cardY = cardY.coerceIn(0f, max(0f, areaHeight - height))
            cardWidth = width
            cardHeight = height
            card.anchor = Anchor.TopLeft
            card.origin = Anchor.TopLeft
            card.x = cardX.px
            card.y = cardY.px
        } else {
            card.anchor = Anchor.TopRight
            card.origin = Anchor.TopRight
            card.x = (-margin).px
            card.y = margin.px
        }
    }

    override fun onUpdate(clock: FrameClock) {
        placeCard()
        super.onUpdate(clock)

        if (isOpen) {
            refreshTime += clock.elapsedFrameTime
            if (refreshTime >= REFRESH_INTERVAL) refresh()
        }
    }

    //region Picking

    /**
     * The children of [component] the tools show, a component drawn as its background ([Background.Component])
     * first, as it's drawn under the others. The tools themselves are left out.
     */
    internal fun childrenOf(component: Component): List<Component> = buildList {
        (component.background as? Background.Component)?.component?.let { add(it) }
        if (component is Container) {
            for (child in component) {
                if (child !== this@DebugTools) add(child)
            }
        }
    }

    /**
     * Whether [component] is in one of the roots the tools show.
     */
    internal fun isAttached(component: Component): Boolean {
        val roots = roots()
        var current: Component? = component
        while (current != null) {
            if (roots.any { it.second === current }) return true
            current = current.parent
        }
        return false
    }

    /**
     * The deepest visible component at ([x], [y]) in the window, the one drawn on top, as a press would find it.
     */
    internal fun pickAt(x: Float, y: Float): Component? {
        for ((name, root) in roots()) {
            // Scenes behind the topmost one aren't drawn.
            if (name == "Scene (behind)") continue

            // A root covers the window, only a scene is worth picking itself.
            val picked = if (name == "Scene") pickIn(root, x, y) else pickInChildren(root, x, y)
            if (picked != null) return picked
        }
        return null
    }

    private fun pickIn(component: Component, x: Float, y: Float): Component? {
        if (component === this || !component.isVisible) return null

        // What's clipped away can't be seen there.
        if (component.clipping != ClipMode.Disabled && !component.containsScenePoint(x, y)) return null

        pickInChildren(component, x, y)?.let { return it }

        val bounds = component.bounds
        return if (bounds.width > 0f && bounds.height > 0f && component.containsScenePoint(x, y)) component else null
    }

    private fun pickInChildren(component: Component, x: Float, y: Float): Component? {
        val children = childrenOf(component)
        for (index in children.indices.reversed()) {
            pickIn(children[index], x, y)?.let { return it }
        }
        return null
    }

    private fun isOnTools(x: Float, y: Float) =
        (card.isVisible && card.containsScenePoint(x, y)) || handle.containsScenePoint(x, y)

    override fun onInputEvent(event: InputEvent): Boolean {
        if (event is PointerEvent && event.pointerId == pickingPointer) {
            if (event.action != PointerEvent.Action.Down && event.action != PointerEvent.Action.Move) pickingPointer = -1
            return true
        }

        if (isPicking) {
            when {
                event is KeyboardEvent && event.isBackPress -> {
                    isPicking = false
                    return true
                }

                event is HoverEvent && !isOnTools(event.x, event.y) -> {
                    hovered = pickAt(event.x, event.y)
                    // Nothing below is hovered meanwhile.
                    return true
                }

                event is PointerEvent && event.action == PointerEvent.Action.Down && !isOnTools(event.x, event.y) -> {
                    pickingPointer = event.pointerId
                    isPicking = false
                    select(pickAt(event.x, event.y))
                    return true
                }
            }
        }

        return super.onInputEvent(event)
    }

    //endregion

    /**
     * Outlines the selected component, and the one under the mouse while picking.
     */
    private inner class Highlight : Canvas() {

        init {
            width = fill()
            height = fill()
        }

        override fun onDraw(renderer: Renderer) {
            if (!isOpen) return
            val accent = Verktex.theme.palette.accent

            (hovered ?: componentsTab.hoveredComponent)?.let { outline(renderer, it, accent.alpha(0.15f), Color4(1f, 0.8f, 0.2f, 1f)) }
            selected?.let { outline(renderer, it, accent.alpha(0.2f), accent.alpha(1f)) }
        }

        private fun outline(renderer: Renderer, component: Component, fill: Color4, border: Color4) {
            if (!component.isVisible || !isAttached(component)) return

            val width = component.bounds.width
            val height = component.bounds.height
            val corners = listOf(
                component.toSceneSpace(0f, 0f),
                component.toSceneSpace(width, 0f),
                component.toSceneSpace(0f, height),
                component.toSceneSpace(width, height),
            ).map { toLocalSpaceFromScene(it.x, it.y) }

            var left = corners[0].x
            var top = corners[0].y
            var right = left
            var bottom = top
            for (corner in corners) {
                left = min(left, corner.x)
                top = min(top, corner.y)
                right = max(right, corner.x)
                bottom = max(bottom, corner.y)
            }

            renderer.drawRect(left, top, max(right - left, 1f), max(bottom - top, 1f), color = fill, borderWidth = 2f, borderColor = border)
        }
    }


    private companion object {
        const val CARD_WIDTH = 380f
        const val CARD_HEIGHT = 620f
        const val MIN_CARD_WIDTH = 300f
        const val MIN_CARD_HEIGHT = 240f

        // Between the card and the window's edges where it first shows.
        const val CARD_MARGIN = 16f

        // How often what the card shows is read again, in seconds.
        const val REFRESH_INTERVAL = 0.25f
    }
}


/**
 * Calls [onDrag] with how far a pointer pressed on it moved since the last call as long as it's held:
 * what moves and sizes the debug tools' card, in the space of [space]. Its children (a close button) get the presses first.
 */
internal class DragArea(

    // The component whose space the distances are in, the pointer's positions being in the window's.
    private val space: Component,

    private val onDrag: (dx: Float, dy: Float) -> Unit,

) : Container() {

    private var pointer = -1
    private var lastX = 0f
    private var lastY = 0f

    override fun onInputEvent(event: InputEvent): Boolean {
        if (dispatchToChildren(event)) return true
        if (event !is PointerEvent) return false

        when (event.action) {
            PointerEvent.Action.Down -> if (pointer == -1) {
                val position = space.toLocalSpaceFromScene(event.x, event.y)
                pointer = event.pointerId
                lastX = position.x
                lastY = position.y
                return true
            }

            PointerEvent.Action.Move -> if (event.pointerId == pointer) {
                val position = space.toLocalSpaceFromScene(event.x, event.y)
                onDrag(position.x - lastX, position.y - lastY)
                lastX = position.x
                lastY = position.y
                return true
            }

            else -> if (event.pointerId == pointer) {
                pointer = -1
                return true
            }
        }
        return false
    }
}
