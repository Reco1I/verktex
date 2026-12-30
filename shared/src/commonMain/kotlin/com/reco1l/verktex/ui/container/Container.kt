package com.reco1l.verktex.ui.container

import com.reco1l.verktex.ui.debug.DebugProperties
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.input.HoverEvent
import com.reco1l.verktex.input.ScrollEvent
import com.reco1l.verktex.worker.RunOnDrawWorker
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Theme
import kotlin.math.*


inline fun Container.container(builder: Container.() -> Unit): Container {
    return Container().apply(builder).also(::plusAssign)
}

/**
 * A container entity that can hold other entities as children. It is responsible for measuring and
 * drawing its children, as well as propagating invalidations to them.
 */
open class Container : Component(), MutableIterable<Component> {

    /**
     * The list of child entities attached to this entity. It is not recommended to modify this list
     * directly, as it may lead to unexpected behavior.
     *
     * Use the provided methods to add or remove children instead.
     */
    protected val children: MutableList<Component> = mutableListOf()

    /**
     * The number of children in this container.
     */
    val childCount
        get() = children.size


    init {
        width = wrap()
        height = wrap()
    }


    //region Attachment

    /**
     * Called when a child is attached to this container.
     */
    open fun onChildAttached(child: Component) {}

    /**
     * Called when a child is detached from this container.
     */
    open fun onChildDetached(child: Component) {}

    //endregion

    //region Measurement

    /**
     * Whether the children are limited to the space this container has for them. Without it they keep the size they
     * ask for even when it's larger, e.g. a background covering more than the screen, or a sprite as large as its
     * texture. Children filling the container are as large as it either way.
     */
    var limitsChildren = true
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    override fun onMeasure(
        parentConstraints: LayoutConstraints,
        contentConstraints: LayoutConstraints
    ): Vec2 {

        var measuredWidth = 0f
        var measuredHeight = 0f

        val childConstraints = contentConstraints.loosen()

        forEach { child ->
            val childMeasuredSize = child.measure(childConstraints.withoutFillLimits(child))

            measuredWidth = max(measuredWidth, child.x.resolve(contentConstraints.availableWidth) + childMeasuredSize.x)
            measuredHeight = max(measuredHeight, child.y.resolve(contentConstraints.availableHeight) + childMeasuredSize.y)
        }

        // The own constraints, so the limits of this container (e.g. minWidth) are what filling
        // children are stretched to.
        val measuredSize = contentConstraints.constrain(Vec2(measuredWidth, measuredHeight)).expand(measurePadding)
        stretchFillingChildren(measuredSize) { childConstraints }
        return measuredSize
    }

    /**
     * Whether the measured size of this container depends on the position of its children on an axis, so that
     * moving one measures it again: only while it wraps its content on that axis, as [onMeasure] does.
     */
    internal open fun measuresChildPositions(horizontal: Boolean) =
        (if (horizontal) width else height) is Dimension.ContentSizeFraction

    /**
     * Whether [child] fills the width while this container wraps its own. Such a child would take
     * all the available space, so it is measured by its content first (see [withoutFillLimits]) and
     * stretched to the container afterwards (see [stretchFillingChildren]).
     */
    protected open fun fillsWrappedWidth(child: Component) =
        width is Dimension.ContentSizeFraction && child.width is Dimension.AvailableSizeFraction

    /**
     * Same as [fillsWrappedWidth] for the height.
     */
    protected open fun fillsWrappedHeight(child: Component) =
        height is Dimension.ContentSizeFraction && child.height is Dimension.AvailableSizeFraction

    /**
     * Removes the limits of the axes [child] fills while this container wraps them, and of those it doesn't fill when
     * this container doesn't [limit its children][limitsChildren].
     */
    protected fun LayoutConstraints.withoutFillLimits(child: Component): LayoutConstraints {
        val freesWidth = fillsWrappedWidth(child) || !limitsChildren && child.width !is Dimension.AvailableSizeFraction
        val freesHeight = fillsWrappedHeight(child) || !limitsChildren && child.height !is Dimension.AvailableSizeFraction

        // Most children are limited on both axes, measured with the same constraints without a copy.
        if (!freesWidth && !freesHeight) {
            return this
        }

        return copy(
            maxWidth = if (freesWidth) Float.POSITIVE_INFINITY else maxWidth,
            maxHeight = if (freesHeight) Float.POSITIVE_INFINITY else maxHeight
        )
    }

    /**
     * Measures again the children filling a wrapped axis, now limited to the content area of the
     * [measuredSize] of this container.
     */
    protected fun stretchFillingChildren(measuredSize: Vec2, constraintsFor: (Component) -> LayoutConstraints) {
        val contentWidth = measuredSize.x - measurePadding.x - measurePadding.z
        val contentHeight = measuredSize.y - measurePadding.y - measurePadding.w

        forEach { child ->
            val fillsWidth = fillsWrappedWidth(child)
            val fillsHeight = fillsWrappedHeight(child)

            if (fillsWidth || fillsHeight) {
                val constraints = constraintsFor(child)

                child.measure(constraints.copy(
                    maxWidth = if (fillsWidth) contentWidth else constraints.maxWidth,
                    maxHeight = if (fillsHeight) contentHeight else constraints.maxHeight
                ))
            }
        }
    }

    override fun onLayout(bounds: Vec4) {
        val contentBounds = contentBounds(bounds)
        forEach { child -> child.layout(contentBounds) }
    }

    /**
     * Returns the area children are laid out in. It is in local space, inside the [bounds] minus
     * the padding.
     */
    protected fun contentBounds(bounds: Vec4) = Vec4(
        x = layoutPadding.x,
        y = layoutPadding.y,
        z = bounds.width - layoutPadding.z,
        w = bounds.height - layoutPadding.w
    )

    //endregion

    //region Input

    /**
     * Whether the input that reaches this container and that no child took is consumed, so that it
     * doesn't reach what is behind: presses, hovers (which hover nothing then, unless this is
     * hoverable) and wheel scrolls. A scroll is only consumed without a [ScrollableContainer] among
     * the ancestors, which still scroll under it, e.g. a list of buttons. Other pointer events are
     * left alone, a pointer pressed elsewhere must still be released there.
     *
     * Off by default, on for [ClickableContainer]s. An overlay covering what is behind turns it on.
     */
    open var isInterceptingInput = false

    override fun onInputEvent(event: InputEvent): Boolean {
        return dispatchToChildren(event) || interceptInput(event)
    }

    /**
     * Gives the event to the children, topmost first, then claims it as a hover when this is
     * hoverable. What [onInputEvent] does before [interceptInput].
     */
    protected fun dispatchToChildren(event: InputEvent): Boolean {
        // Topmost children (drawn last) get the event first.
        for (child in children.asReversed()) {

            // A hidden child isn't drawn, so it can't be interacted with either.
            if (!child.isVisible) {
                continue
            }

            // Only presses, wheel scrolls and hovers go to the children under the pointer. Every other
            // event goes to all of them, so a pressed component keeps following its pointer after
            // it left its bounds.
            if (event is PointerEvent
                && event.action == PointerEvent.Action.Down
                && !child.containsScenePoint(event.x, event.y)) {
                continue
            }

            if (event is ScrollEvent && !child.containsScenePoint(event.x, event.y)) {
                continue
            }

            if (event is HoverEvent && !child.containsScenePoint(event.x, event.y)) {
                continue
            }

            if (child.onInputEvent(event)) {
                return true
            }
        }
        return claimHover(event)
    }

    /**
     * Consumes the event if this [isInterceptingInput] and it's one that is intercepted.
     */
    protected fun interceptInput(event: InputEvent): Boolean {
        if (!isInterceptingInput) {
            return false
        }

        return when (event) {
            is PointerEvent -> event.action == PointerEvent.Action.Down
            is HoverEvent -> true
            is ScrollEvent -> !hasScrollableAncestor()
            else -> false
        }
    }

    private fun hasScrollableAncestor(): Boolean {
        var current = parent
        while (current != null) {
            if (current is ScrollableContainer) return true
            current = current.parent
        }
        return false
    }

    //endregion


    //region Update

    override fun onUpdate(clock: FrameClock) {
        // Indexed loop, children can be added or removed while updating.
        var i = 0
        while (i < children.size) {
            children.getOrNull(i)?.update(clock)
            i++
        }
    }

    //endregion

    //region Drawing

    override fun calculateTransformations() {
        super.calculateTransformations()
        children.forEach { it.calculateTransformations() }
    }


    /**
     * Draw a child component.
     *
     * This method can be overridden to customize the drawing behavior of child components.
     */
    protected open fun onDrawChild(renderer: Renderer, child: Component) {
        child.draw(renderer)
    }


    /**
     * The index of the first child to draw, the ones before it aren't drawn.
     */
    protected open fun firstDrawnChildIndex() = 0

    /**
     * A child drawn over the other ones, whatever its place among them, e.g. the selected item of a list whose
     * glow covers its neighbors. Input still reaches the children in their order.
     */
    var frontChild: Component? = null

    override fun onDraw(renderer: Renderer) {
        val clip = renderer.clipBounds
        val front = frontChild?.takeIf { it.parent === this }

        renderer.pushTint(color)

        for (index in firstDrawnChildIndex() until children.size) {
            val child = children[index]

            if (child === front) {
                continue
            }

            // Children fully outside the visible area cannot be seen, so they are not drawn.
            if (!child.intersectsSceneRect(clip.x, clip.y, clip.z, clip.w)) {
                continue
            }
            onDrawChild(renderer, child)
        }

        if (front != null && front.intersectsSceneRect(clip.x, clip.y, clip.z, clip.w)) {
            onDrawChild(renderer, front)
        }

        renderer.popTint()
    }

    //endregion

    //region Child management

    /**
     * Removes all children from this component and detaches them.
     */
    @RunOnDrawWorker
    fun clearChildren() {
        children.forEach { child ->
            child.parent = null
            child.onDetached()
        }
        children.clear()
        invalidateMeasure()
    }

    /**
     * Adds a child to this container and attaches it.
     */
    @RunOnDrawWorker
    operator fun plusAssign(child: Component) {
        children.add(child)
        child.parent = this
        child.onAttached()
        invalidateMeasure()
    }

    /**
     * Adds a child to this container at the specified index and attaches it.
     */
    @RunOnDrawWorker
    fun add(index: Int, child: Component) {
        children.add(index, child)
        child.parent = this
        child.onAttached()
        invalidateMeasure()
    }

    /**
     * Adds a child behind every other child of this container and attaches it.
     */
    @RunOnDrawWorker
    fun addToBack(child: Component) = add(0, child)

    /**
     * Removes a child from this container and detaches it.
     */
    @RunOnDrawWorker
    operator fun minusAssign(child: Component) {
        children.remove(child)
        child.parent = null
        child.onDetached()
        invalidateMeasure()
    }

    /**
     * Adds a child to this container and attaches it.
     */
    @RunOnDrawWorker
    operator fun Component.unaryPlus() {
        this@Container += this
    }

    /**
     * Removes a child from this container and detaches it.
     */
    @RunOnDrawWorker
    operator fun Component.unaryMinus() {
        this@Container -= this
    }


    /**
     * Returns the child at the specified index.
     */
    operator fun get(index: Int): Component {
        return children[index]
    }

    /**
     * Whether this container contains the specified child.
     */
    operator fun contains(child: Component): Boolean {
        return children.contains(child)
    }

    /**
     * Sets the child at the specified index to the given child, detaching the old child and attaching the new one.
     */
    @RunOnDrawWorker
    operator fun set(index: Int, child: Component) {
        val oldChild = children[index]
        oldChild.parent = null
        oldChild.onDetached()

        children[index] = child
        child.parent = this
        child.onAttached()
        invalidateMeasure()
    }


    override fun iterator() = children.iterator()

    //endregion

    //region Utils

    /**
     * Moves the specified child to the front of the drawing order, making it appear above all other children.
     */
    @RunOnDrawWorker
    fun Component.moveToFront() {
        if (this.parent != this@Container) {
            throw IllegalArgumentException("The component is not a child of this container.")
        }
        children.remove(this)
        children.add(this)
    }

    /**
     * Moves the specified child to the back of the drawing order, making it appear below all other children.
     */
    @RunOnDrawWorker
    fun Component.moveToBack() {
        if (this.parent != this@Container) {
            throw IllegalArgumentException("The component is not a child of this container.")
        }
        children.remove(this)
        children.add(0, this)
    }


    /**
     * Moves [child] to [index] among the children, which is its place in the drawing order and in the layouts placing
     * the children one after another. It isn't detached meanwhile.
     */
    @RunOnDrawWorker
    fun moveChild(child: Component, index: Int) {
        require(child.parent === this) { "The component is not a child of this container." }

        if (children.getOrNull(index) === child) {
            return
        }
        children.remove(child)
        children.add(index.coerceIn(0, children.size), child)
        invalidateMeasure()
    }

    /**
     * Propagates the given action to this component and all of its children recursively.
     */
    fun propagate(action: (Component) -> Unit) {
        action(this)
        children.forEach { child ->
            if (child is Container) {
                child.propagate(action)
            } else {
                action(child)
            }
        }
    }

    /**
     * Propagates the given action to this component and all of its children recursively, stopping
     * if the action returns true for any component.
     */
    fun propagateConsumable(action: (Component) -> Boolean): Boolean {
        if (action(this)) return true
        children.forEach { child ->
            if (child is Container) {
                if (child.propagateConsumable(action)) return true
            } else {
                if (action(child)) return true
            }
        }
        return false
    }

    //endregion


    override fun describe(properties: DebugProperties) {
        super.describe(properties)
        properties.section("Container") {
            add("Children", childCount)
            add("Intercepts input", isInterceptingInput)
            add("Limits children", limitsChildren)
        }
    }
}


