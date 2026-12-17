package com.reco1l.verktex.ui.control

import kotlin.concurrent.Volatile
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.*
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.HoverEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.math.interpolateFloat
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.transitionSlot
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.coverParentPadding
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.animatableFloat
import com.reco1l.verktex.ui.animate
import kotlin.math.*
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Icon
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.ui.shape.Box

/**
 * A menu opened from a [trigger]: rows of buttons ([addButton]), of any component ([addItem]), separators between
 * groups of rows ([addSeparator]), and of submenus ([addSubmenu]), dropdowns of their own opened beside the row that opens them, which is selected while they're open,
 * and close with the menu.
 */
class Dropdown(var trigger: Component) : ScrollableContainer() {

    /**
     * Where the menu opens around its [trigger].
     */
    enum class Placement {
        /**
         * Below the trigger, or above it when there's more space there, at least as wide as it.
         */
        Vertical,

        /**
         * Beside the trigger, on its right or on its left when there's no space on its right, from its top. A submenu's.
         */
        Side
    }

    /**
     * Where the menu opens around its [trigger].
     */
    var placement = Placement.Vertical

    /**
     * Whether a menu opened below or above its [trigger] is at least as wide as it. Otherwise it's as wide as its rows,
     * for a trigger much wider than the menu, such as a list item.
     */
    var matchesTriggerWidth = true

    /**
     * The menu this one is a submenu of, see [addSubmenu].
     */
    var parentMenu: Dropdown? = null
        private set

    /**
     * The menu the chain of submenus this menu is in starts from.
     */
    val rootMenu: Dropdown
        get() = parentMenu?.rootMenu ?: this

    // The submenu that's open, there's at most one.
    private var openSubmenu: Dropdown? = null

    /**
     * Whether the dropdown menu is currently expanded or not.
     */
    val isExpanded
        get() = host != null

    /**
     * A callback that is invoked when the dropdown menu is expanded.
     */
    var onExpand: (() -> Unit)? = null

    /**
     * A callback that is invoked when the dropdown menu is collapsed.
     */
    var onCollapse: (() -> Unit)? = null


    // The container the menu is shown in: the overlay host if there's one (e.g. the stage of the UI
    // test browser), otherwise the scene.
    private var host: Container? = null

    @Volatile
    private var isRemovalScheduled = false

    // The expansion or collapse animation, either cancels the other.
    private val expansion = transitionSlot()
    // The fraction of the menu's height that is shown, the height itself is limited to the space
    // around the trigger, which is only known on update.
    private var heightFraction = 0f
    private val menuHeightFraction = animatableFloat(
        get = { heightFraction },
        set = { heightFraction = it }
    )

    private var menuX = 0f
    private var menuY = 0f

    // Whether the menu jumps to its position on the next update instead of moving there.
    private var snapPosition = false


    private val optionsContainer: LinearContainer

    // Covers the host with its padding (e.g. a scene's safe area) and without padding of its own,
    // so the menu is positioned in the host's space.
    private val wrapper = object : Container() {

        init {
            width = fill()
            height = fill()
            padding = coverParentPadding()
        }


        // The fingers that pressed the backdrop or the menu, only their events are handled, so
        // components outside of the host still get the moves and releases of their own presses.
        private val pressedPointers = mutableSetOf<Int>()

        override fun onInputEvent(event: InputEvent): Boolean {

            // While closing the menu must not block the scene below.
            if (!isExpanded) {
                pressedPointers.clear()
                return false
            }

            if (event is PointerEvent) {

                // A press on the menus this one is a submenu of is theirs: it closes this one, unless it's on the row
                // that opened it, which closes it itself.
                if (event.action == PointerEvent.Action.Down && isOnParentMenus(event.x, event.y)) {
                    if (!trigger.containsScenePoint(event.x, event.y)) {
                        hide()
                    }
                    return false
                }

                // The menu is modal, presses outside of it must not reach the scene below.
                if (event.action == PointerEvent.Action.Down) {
                    pressedPointers += event.pointerId
                    super.onInputEvent(event)
                    return true
                }

                if (event.pointerId !in pressedPointers) {
                    return false
                }

                if (event.action != PointerEvent.Action.Move) {
                    pressedPointers -= event.pointerId
                }

                // Outside of every menu of the chain, it closes them all.
                if (!super.onInputEvent(event) && !this@Dropdown.containsScenePoint(event.x, event.y)) {
                    rootMenu.hide()
                }

                return true
            }

            // Nothing below is hovered either, but the menus this one is a submenu of.
            if (event is HoverEvent) {
                if (isOnParentMenus(event.x, event.y)) {
                    return false
                }
                super.onInputEvent(event)
                return true
            }

            return super.onInputEvent(event)
        }

    }



    init {
        width = wrap()
        height = 0f.px
        scrollAxes = Axis.Y
        clipping = ClipMode.Bounds

        radius = themed { CornerRadius(radius.md) }
        background = Background.Color(themed { palette.surface })
        // Raised over what it's opened above, as cards and modals are.
        border = themed { cardStyle.elevation.border }
        shadow = themed { cardStyle.elevation.shadow }

        alpha = 0f

        optionsContainer = linearContainer {
            width = fill()
            orientation = Orientation.Vertical
            spacing = 4f.dip
            padding = Padding(4f.dip)
        }

        wrapper += this
    }

    override fun onUpdate(clock: FrameClock) {

        val host = host

        if (host != null) {
            // In the space of the host, which the menu is positioned in.
            val (triggerSceneLeft, triggerSceneTop) = trigger.toSceneSpace(0f, 0f)
            val (triggerSceneRight, triggerSceneBottom) = trigger.toSceneSpace(trigger.bounds.width, trigger.bounds.height)
            val (triggerTopLeftX, triggerTopLeftY) = host.toLocalSpaceFromScene(triggerSceneLeft, triggerSceneTop)
            val (triggerBottomRightX, triggerBottomRightY) = host.toLocalSpaceFromScene(triggerSceneRight, triggerSceneBottom)

            if (placement == Placement.Side) {
                updateSidePosition(clock, host, triggerTopLeftX, triggerTopLeftY, triggerBottomRightX)
                super.onUpdate(clock)
                return
            }

            // The menu is at least as wide as the trigger, so it reads as coming out of it.
            if (matchesTriggerWidth) {
                minWidth = (triggerBottomRightX - triggerTopLeftX).px
            }

            val spaceBelow = host.bounds.height - triggerBottomRightY
            val expandUpwards = triggerTopLeftY > spaceBelow && spaceBelow < optionsContainer.measuredSize.y

            // Height of the dropdown menu is limited to the available space below or above the trigger,
            // depending on the expansion direction.
            val menuHeight = min(optionsContainer.measuredSize.y, if (expandUpwards) triggerTopLeftY else spaceBelow) * heightFraction
            height = menuHeight.px

            // Position of the dropdown menu is clamped to the host bounds, so it doesn't go off.
            // Essentially it will always be aligned to the trigger, but if the trigger is too close
            // to the right edge of the host, the dropdown will be shifted to the left to fit within
            // it.
            val targetX = triggerTopLeftX + min(0f, host.bounds.width - triggerTopLeftX - optionsContainer.bounds.width)

            // The edge of the trigger the menu is attached to, it grows away from it.
            val targetY = if (expandUpwards) triggerTopLeftY else triggerBottomRightY

            // Bounds are only updated on the draw worker, so the position is tracked separately. It
            // follows the trigger, which can move while the menu is open, so it's smoothed towards it.
            if (snapPosition) {
                snapPosition = false
                menuX = targetX
                menuY = targetY
            }
            menuX = clock.interpolateFloat(0.2f, menuX, targetX)
            menuY = clock.interpolateFloat(0.2f, menuY, targetY)

            x = menuX.px
            y = (if (expandUpwards) menuY - menuHeight else menuY).px
        }

        super.onUpdate(clock)
    }

    // Beside the trigger, against the edges of the menu the trigger is in, if any, rather than the trigger's own.
    private fun updateSidePosition(clock: FrameClock, host: Container, triggerLeft: Float, triggerTop: Float, triggerRight: Float) {
        var left = triggerLeft
        var right = triggerRight

        parentMenu?.let { parent ->
            val (parentSceneLeft, parentSceneTop) = parent.toSceneSpace(0f, 0f)
            val (parentSceneRight, _) = parent.toSceneSpace(parent.bounds.width, parent.bounds.height)
            left = host.toLocalSpaceFromScene(parentSceneLeft, parentSceneTop).x
            right = host.toLocalSpaceFromScene(parentSceneRight, parentSceneTop).x
        }

        val menuWidth = optionsContainer.measuredSize.x
        val contentHeight = min(optionsContainer.measuredSize.y, host.bounds.height)

        height = (contentHeight * heightFraction).px

        val opensRight = right + menuWidth <= host.bounds.width || left - menuWidth < 0f
        val targetX = (if (opensRight) right else left - menuWidth).coerceIn(0f, max(0f, host.bounds.width - menuWidth))
        // From the trigger's top, moved up as needed to fit.
        val targetY = triggerTop.coerceIn(0f, max(0f, host.bounds.height - contentHeight))

        if (snapPosition) {
            snapPosition = false
            menuX = targetX
            menuY = targetY
        }
        menuX = clock.interpolateFloat(0.2f, menuX, targetX)
        menuY = clock.interpolateFloat(0.2f, menuY, targetY)

        x = menuX.px
        y = menuY.px
    }

    private fun isOnParentMenus(x: Float, y: Float): Boolean {
        var menu = parentMenu
        while (menu != null) {
            if (menu.isExpanded && menu.containsScenePoint(x, y)) {
                return true
            }
            menu = menu.parentMenu
        }
        return false
    }

    private fun scheduleRemoval() {
        // Scheduled once, the update worker runs more often than the draw worker.
        if (isRemovalScheduled) {
            return
        }
        isRemovalScheduled = true

        Verktex.scheduleOnDraw {
            // It might have been shown again meanwhile.
            if (!isExpanded) {
                wrapper.removeSelf()
            }
            isRemovalScheduled = false
        }
    }

    //region Buttons

    fun addButton(block: TextButton.() -> Unit): TextButton {
        val button = TextButton().apply {
            width = Dimension.FillAvailable
            variant = Button.Variant.Ghost
            alignment = Anchor.CenterLeft
            block()
        }

        optionsContainer += button
        return button
    }

    /**
     * Adds a row of any [component], e.g. a slider, as wide as the menu when it fills the available width.
     */
    fun <T : Component> addItem(component: T): T {
        optionsContainer += component
        return component
    }

    /**
     * Adds a thin line across the menu, between groups of rows.
     */
    fun addSeparator(): Box {
        val separator = Box().apply {
            width = Dimension.FillAvailable
            height = 1f.dip
            color = themed { palette.border }
        }

        optionsContainer += separator
        return separator
    }

    /**
     * Adds a row that opens a submenu beside it, set up by [content]: a [Dropdown] whose [parentMenu] is this one,
     * which closes with it. A press on any other row of this menu closes the submenu, and one out of every menu closes
     * them all; an action that's done with the menus closes them with [hideAll].
     */
    fun addSubmenu(block: TextButton.() -> Unit, content: Dropdown.() -> Unit): Dropdown {
        lateinit var submenu: Dropdown

        val row = addButton {
            // Room on the right for the chevron, which is at the row's right edge rather than after its text.
            padding = themed {
                val size = buttonStyle[density]
                Padding(
                    left = size.horizontalPadding,
                    right = (size.horizontalPadding.toPixels() + size.iconSize.toPixels() + size.iconSpacing.toPixels()).px,
                )
            }
            block()
            this += Icon(FAIcon.ChevronRight).apply {
                anchor = Anchor.CenterRight
                origin = Anchor.CenterRight
                // Into the room the padding keeps, so it's as far from the edge as the text is on the left.
                x = themed { buttonStyle[density].let { (it.iconSize.toPixels() + it.iconSpacing.toPixels()).px } }
                iconSize = themed { buttonStyle[density].iconSize }
                // Tinted by the button, as its text is.
                color = Colors.White
            }
            onActionUp = {
                if (submenu.isExpanded) submenu.hide() else openSubmenu(submenu)
            }
        }

        submenu = Dropdown(row).apply {
            placement = Placement.Side
            parentMenu = this@Dropdown
            content()
        }
        return submenu
    }

    private fun openSubmenu(submenu: Dropdown) {
        openSubmenu?.takeIf { it !== submenu }?.hide()
        openSubmenu = submenu
        submenu.show()
        // The row shows which submenu is open.
        (submenu.trigger as? Button)?.isSelected = true
    }

    fun clearButtons() {
        openSubmenu?.hide()
        optionsContainer.clearChildren()
    }

    fun forEachButton(action: (TextButton) -> Unit) {
        optionsContainer.forEach { if (it is TextButton) action(it) }
    }

    //endregion

    //region Visibility

    fun show() {
        val wasExpanded = isExpanded
        // Above the overlay it was opened from, or the scene, which an overlay can stop drawing.
        // A submenu is shown above the menu it opens from.
        val host = parentMenu?.host ?: Verktex.overlayHost ?: if (Verktex.isInOverlay(trigger)) Verktex.overlays else Verktex.scene

        this.host = host

        // Shown in the host, it looks as its trigger does, e.g. a select in a part of the UI with a theme of its own.
        val triggerTheme = trigger.theme.resolved
        theme.override = triggerTheme.takeIf { it !== host.theme.resolved }

        wrapper.removeSelf()
        host += wrapper

        if (!wasExpanded) {
            // Where the trigger is once laid out, if it wasn't still visible from a previous show.
            snapPosition = alpha == 0f

            expansion.run {
                animate(menuHeightFraction, 1f, 0.2f, Easing.OutQuint)
                fadeTo(1f, 0.2f, Easing.OutQuint)
            }

            onExpand?.invoke()
        }
    }

    /**
     * Closes the menu and its submenus.
     */
    fun hide() {
        if (host == null) {
            return
        }

        openSubmenu?.hide()
        parentMenu?.let {
            if (it.openSubmenu === this) it.openSubmenu = null
            (trigger as? Button)?.isSelected = false
        }

        host = null

        expansion.run {
            animate(menuHeightFraction, 0f, 0.2f, Easing.OutExpo)
            fadeTo(0f, 0.2f, Easing.OutQuint).after { scheduleRemoval() }
        }
        onCollapse?.invoke()
    }

    /**
     * Closes every menu of the chain this one is in, from the [rootMenu].
     */
    fun hideAll() = rootMenu.hide()

    //endregion

}