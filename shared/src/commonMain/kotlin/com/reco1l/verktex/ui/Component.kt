package com.reco1l.verktex.ui

import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.bindables.ComponentBindings
import com.reco1l.verktex.PerformanceStats
import com.reco1l.verktex.graphics.BlendMode
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.ui.debug.DebugProperties
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.input.HoverEvent
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.Shadow
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Mat2
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.px
import com.reco1l.verktex.math.almostEquals
import com.reco1l.verktex.settings.VerktexSettings
import com.reco1l.verktex.time.FrameClock
import kotlin.math.max
import kotlin.math.min

/**
 * The base class for all UI components.
 *
 * This class provides the basic functionality for size, position, transformations, drawing, updating,
 * input handling, and layout of UI components.
 *
 * All UI components should inherit from this class and implement the [onDraw], [onMeasure], and [onLayout]
 * methods to define their specific behavior.
 *
 * This class goes in hand with [Container], which is a special type of component that can
 * contain other components and manage their layout.
 */
abstract class Component {

    /**
     * The theme of this component and its children, see [ThemeScope]. Declared first since themeable
     * properties register themselves while the component is constructed.
     */
    val theme = ThemeScope(this)

    /**
     * The values of this component that depend on the strings of the locale, see [LocaleScope].
     */
    val locale = LocaleScope()

    //region Size

    /**
     * The width specification of the component.
     *
     * This specifies the dimension and how should it be interpreted, but it doesn't provide the real
     * value of it. To get the final value in pixels use [bounds].
     *
     * @see Dimension
     */
    var width: Dimension by themeable(wrap()) { invalidateMeasure() }

    /**
     * The height specification of the component.
     *
     * This specifies the dimension and how should it be interpreted, but it doesn't provide the real
     * value of it. To get the final value in pixels use [bounds].
     *
     * @see Dimension
     */
    var height: Dimension by themeable(wrap()) { invalidateMeasure() }

    /**
     * The minimum width of the component, either fixed or relative to the available width. It wins over [maxWidth].
     */
    var minWidth: Dimension.ConstraintDriven? = null
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    /**
     * The maximum width of the component, either fixed or relative to the available width.
     */
    var maxWidth: Dimension.ConstraintDriven? = null
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    /**
     * The minimum height of the component, either fixed or relative to the available height. It wins over [maxHeight].
     */
    var minHeight: Dimension.ConstraintDriven? = null
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    /**
     * The maximum height of the component, either fixed or relative to the available height.
     */
    var maxHeight: Dimension.ConstraintDriven? = null
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    /**
     * Sets the size to the given amount of pixels.
     */
    fun setSize(width: Float, height: Float) {
        this.width = width.px
        this.height = height.px
    }

    /**
     * Called when the size of this component changes.
     */
    protected open fun onSizeChanged() {}

    //endregion

    //region Position

    /**
     * The X position specification of the component.
     *
     * This specifies the dimension and how should it be interpreted, but it doesn't provide the real
     * value of it. To get the final value in pixels use [bounds].
     *
     * @see Dimension.ConstraintDriven
     */
    var x: Dimension.ConstraintDriven = 0f.px
        set(value) {
            if (field == value) return
            field = value
            onPositionSpecChanged(horizontal = true)
        }

    /**
     * The Y position specification of the component.
     *
     * This specifies the dimension and how should it be interpreted, but it doesn't provide the real
     * value of it. To get the final value in pixels use [bounds].
     *
     * @see Dimension.ConstraintDriven
     */
    var y: Dimension.ConstraintDriven = 0f.px
        set(value) {
            if (field == value) return
            field = value
            onPositionSpecChanged(horizontal = false)
        }

    /**
     * Where the component should be anchored in the parent.
     *
     * @see Anchor
     */
    var anchor = Anchor.TopLeft
        set(value) {
            if (field == value) return
            field = value
            invalidateLayout()
        }

    /**
     * Where the component should be anchored in itself. This is relative to the component's size.
     *
     * @see Anchor
     */
    var origin = Anchor.TopLeft
        set(value) {
            if (field == value) return
            field = value
            invalidateLayout()
        }

    // A position only places the component in its parent, the parent's size depends on it only when it wraps its
    // content around its children's positions: moving a component doesn't measure every ancestor again.
    private fun onPositionSpecChanged(horizontal: Boolean) {
        invalidateLayout()

        val parent = parent
        if (parent != null && parent.measuresChildPositions(horizontal)) {
            parent.invalidateMeasure()
        }
    }

    /**
     * The position in pixels, from the [anchor] in the parent: [x] and [y], resolved with the size the parent was laid
     * out with if they're relative to it. Where the component was placed is in its [bounds].
     */
    var position: Vec2
        get() {
            val x = x
            val y = y
            if (x is Dimension.Fixed && y is Dimension.Fixed) {
                return Vec2(x.toPixels(), y.toPixels())
            }
            val parent = parent ?: return Vec2(x.resolve(0f), y.resolve(0f))
            val padding = parent.layoutPadding
            return Vec2(
                x.resolve(parent.bounds.width - padding.x - padding.z),
                y.resolve(parent.bounds.height - padding.y - padding.w)
            )
        }
        set(value) = setPosition(value.x, value.y)

    /**
     * Sets the position to the given amount of pixels.
     */
    fun setPosition(x: Float, y: Float) {
        this.x = x.px
        this.y = y.px
    }

    /**
     * Called when the position of this component changes.
     */
    open fun onPositionChanged() {}

    //endregion

    //region Transformations

    /**
     * Where the component should be rotated around. This is relative to the component's size.
     */
    var rotationOrigin = Anchor.Center
        set(value) {
            if (field == value) return
            field = value
            invalidateTransformations()
        }

    /**
     * Where the component should be scaled around. This is relative to the component's size.
     */
    var scaleOrigin = Anchor.Center
        set(value) {
            if (field == value) return
            field = value
            invalidateTransformations()
        }

    /**
     * Where the component should be skewed around. This is relative to the component's size.
     */
    var skewOrigin = Anchor.Center
        set(value) {
            if (field == value) return
            field = value
            invalidateTransformations()
        }

    /**
     * The scale in the X axis.
     */
    var scaleX = 1f
        set(value) {
            if (field.almostEquals(value)) return
            field = value
            invalidateTransformations()
        }

    /**
     * The scale in the Y axis.
     */
    var scaleY = 1f
        set(value) {
            if (field.almostEquals(value)) return
            field = value
            invalidateTransformations()
        }

    /**
     * The scale of the component. This is a convenience property that sets both [scaleX] and
     * [scaleY] to the same value.
     *
     * Its getter returns the maximum of [scaleX] and [scaleY], which can be useful for
     * determining the overall scale of the component.
     */
    var scale
        get() = max(scaleX, scaleY)
        set(value) {
            scaleX = value
            scaleY = value
        }

    /**
     * The translation in the X axis.
     *
     * Translations does not affect the layout system. Similarly to how CSS translate() works.
     */
    var translationX: Dimension.ConstraintDriven = 0f.px
        set(value) {
            if (field == value) return
            field = value
            invalidateTransformations()
        }

    /**
     * The translation in the Y axis.
     *
     * Translations does not affect the layout system. Similarly to how CSS translate() works.
     */
    var translationY: Dimension.ConstraintDriven = 0f.px
        set(value) {
            if (field == value) return
            field = value
            invalidateTransformations()
        }

    /**
     * The skew of the component in degrees along the X axis, around [skewOrigin]: points move
     * horizontally by the tangent of the angle times their distance below the origin, as CSS's
     * skewX(). It doesn't affect the layout.
     */
    var skewX = 0f
        set(value) {
            if (field.almostEquals(value)) return
            field = value
            invalidateTransformations()
        }

    /**
     * The skew of the component in degrees along the Y axis, around [skewOrigin]: points move
     * vertically by the tangent of the angle times their distance right of the origin, as CSS's
     * skewY(). It doesn't affect the layout.
     */
    var skewY = 0f
        set(value) {
            if (field.almostEquals(value)) return
            field = value
            invalidateTransformations()
        }

    /**
     * The rotation of the component in degrees around the X axis, through [rotationOrigin]: it tilts
     * forwards or backwards, projected without perspective (its height shrinks by the cosine of the
     * angle, and past 90 degrees it shows mirrored). It doesn't affect the layout.
     */
    var rotationX = 0f
        set(value) {
            if (field.almostEquals(value)) return
            field = value
            invalidateTransformations()
        }

    /**
     * The rotation of the component in degrees around the Y axis, through [rotationOrigin]: it turns
     * sideways, projected without perspective (its width shrinks by the cosine of the angle, and past
     * 90 degrees it shows mirrored). It doesn't affect the layout.
     */
    var rotationY = 0f
        set(value) {
            if (field.almostEquals(value)) return
            field = value
            invalidateTransformations()
        }

    /**
     * The rotation of the component in degrees of the Z axis.
     */
    var rotationZ = 0f
        set(value) {
            if (field.almostEquals(value)) return
            field = value
            invalidateTransformations()
        }

    /**
     * The transformation matrix from local space to parent space.
     *
     * **It is not recomended to update this [Mat2] outside [calculateTransformations] as it might
     * cause inconsistencies on the layout system.**
     */
    protected val localToParentMatrix = Mat2()

    /**
     * The transformation matrix from parent space to local space.
     *
     * **It is not recomended to update this [Mat2] outside [calculateTransformations] as it might
     * cause inconsistencies on the layout system.**
     */
    protected val parentToLocalMatrix = Mat2()

    /**
     * The transformation matrix from local space to scene space.
     *
     * **It is not recomended to update this [Mat2] outside [calculateTransformations] as it might
     * cause inconsistencies on the layout system.**
     */
    protected val localToSceneMatrix = Mat2()

    /**
     * The transformation matrix from scene space to local space.
     *
     * **It is not recomended to update this [Mat2] outside [calculateTransformations] as it might
     * cause inconsistencies on the layout system.**
     */
    protected val sceneToLocalMatrix = Mat2()

    /**
     * The transformation matrix from local space to scene space, see [localToSceneMatrix].
     */
    internal val localToScene: Mat2
        get() = localToSceneMatrix

    /**
     * Calculates the transformations of the component into the transformation matrices:
     * * [localToParentMatrix]
     * * [parentToLocalMatrix]
     * * [localToSceneMatrix]
     * * [sceneToLocalMatrix]
     *
     * Default implementation will apply the following transformations:
     * [x], [y], [scaleX], [scaleY], [skewX], [skewY], [rotationX], [rotationY], [rotationZ]
     */
    open fun calculateTransformations() {
        // Up to date until something invalidates them again, also when a parent's recalculation reached it.
        transformationsInvalid = false

        // Mat2 operations are applied after the existing ones, so the order here is the order in
        // which they affect a local point: scale, skew, rotate and finally move to the layout position.
        localToParentMatrix.apply {
            identity()

            if (scaleX != 1f || scaleY != 1f) {
                val scaleCenterX = bounds.width * scaleOrigin.x
                val scaleCenterY = bounds.height * scaleOrigin.y

                translate(-scaleCenterX, -scaleCenterY)
                scale(scaleX, scaleY)
                translate(scaleCenterX, scaleCenterY)
            }

            if (skewX != 0f || skewY != 0f) {
                val skewCenterX = bounds.width * skewOrigin.x
                val skewCenterY = bounds.height * skewOrigin.y

                translate(-skewCenterX, -skewCenterY)
                skew(skewX, skewY)
                translate(skewCenterX, skewCenterY)
            }

            if (rotationX != 0f || rotationY != 0f || rotationZ != 0f) {
                val rotationCenterX = bounds.width * rotationOrigin.x
                val rotationCenterY = bounds.height * rotationOrigin.y

                translate(-rotationCenterX, -rotationCenterY)
                // Around X and Y first, projected without perspective, then around Z in the screen's plane.
                if (rotationX != 0f || rotationY != 0f) {
                    rotate3D(rotationX, rotationY)
                }
                if (rotationZ != 0f) {
                    rotate(rotationZ)
                }
                translate(rotationCenterX, rotationCenterY)
            }

            // Fractions of the translation are relative to the component's own size, as in CSS.
            translate(bounds.x + translationX.resolve(bounds.width), bounds.y + translationY.resolve(bounds.height))
        }

        // Only hit tests and conversions to local space read the inverses, they're inverted when first read.
        inversesInvalid = true

        val parent = parent

        // concat() applies the given matrix first, so the local transform goes into the parent's.
        if (parent != null) {
            localToSceneMatrix.set(parent.localToSceneMatrix)
            localToSceneMatrix.concat(localToParentMatrix)
        } else {
            localToSceneMatrix.set(localToParentMatrix)
            applyRootTransformation(localToSceneMatrix)
        }

        background.calculateTransformations()
    }

    /**
     * Applies to [matrix], the transformation of this component to the window when it has no parent, how the
     * space it's laid out in is placed in the window. Scenes laid out in the engine's
     * [resolution][com.reco1l.verktex.Verktex.resolutionPolicy] are scaled and moved there.
     */
    internal open fun applyRootTransformation(matrix: Mat2) {}

    // Whether parentToLocalMatrix and sceneToLocalMatrix are behind the matrices they invert.
    private var inversesInvalid = true

    private fun validateInverses() {
        if (!inversesInvalid) {
            return
        }
        inversesInvalid = false

        parentToLocalMatrix.set(localToParentMatrix)
        parentToLocalMatrix.invertOrNaN()

        sceneToLocalMatrix.set(localToSceneMatrix)
        sceneToLocalMatrix.invertOrNaN()
    }

    /**
     * Converts a pair of coordinates to scene space.
     */
    fun toSceneSpace(x: Float, y: Float): Vec2 {
        validateTransformationChain()
        return localToSceneMatrix.transform(x, y)
    }

    /**
     * Converts a pair of coordinates to parent's local space.
     */
    fun toParentSpace(x: Float, y: Float): Vec2 {
        validateTransformations()
        return localToParentMatrix.transform(x, y)
    }

    /**
     * Converts a pair of coordinates to local space from a parent space.
     */
    fun toLocalSpaceFromParent(x: Float, y: Float): Vec2 {
        validateTransformations()
        validateInverses()
        return parentToLocalMatrix.transform(x, y)
    }

    /**
     * Converts a pair of coordinates to local space from a scene space.
     */
    fun toLocalSpaceFromScene(x: Float, y: Float): Vec2 {
        // Transformations are calculated as components are drawn, a conversion before that (input, layout) brings
        // the ones it depends on up to date.
        validateTransformationChain()
        validateInverses()
        return sceneToLocalMatrix.transform(x, y)
    }

    //endregion

    //region Appearance

    /**
     * The color of the component, without an alpha: its opacity is [alpha], so changing one never
     * changes the other.
     *
     * It's multiplied into everything its descendants draw, as the alpha is, so white leaves them as
     * they are: coloring or fading the color of a container tints its whole subtree. A container's own
     * background and border aren't tinted by its own color, only by its ancestors'.
     */
    var color: Color3 by themeable(Colors.White)

    /**
     * The opacity of the component, from 0 to 1, multiplied into everything it and its children
     * draw.
     */
    var alpha = 1f

    /**
     * Sets the [color]'s channels, from 0 to 1.
     */
    fun setColor(red: Float, green: Float, blue: Float) {
        color = Color3(red, green, blue)
    }

    /**
     * Determines how the component should be clipped.
     */
    var clipping: ClipMode = ClipMode.Disabled

    /**
     * The border drawn along the inner edge of this component. Null for none.
     */
    var border: Border by themeable(Border.None)

    /**
     * The shadow drawn below this component, following its shape.
     */
    var shadow: Shadow by themeable(Shadow.None)

    /**
     * The radius of each corner of this component, which rounds its background, border and shadow.
     */
    var radius: CornerRadius by themeable(CornerRadius.Zero)

    //endregion

    //region Background

    /**
     * What this component is filled with behind its content, a color, a texture, a component
     * (only for containers) or a blur of what is behind, following its shape and under its border.
     */
    var background: Background by ThemeableProperty(this, Background.None) { old, new ->
        // Attached first, it checks it can be the background of this component.
        new.attach(this)
        old.detach(this)
        invalidateMeasure()
    }

    //endregion

    //region Theme

    /**
     * Creates a property that can be assigned [themed] values, which are resolved with the theme of
     * this component and again whenever it changes. [onChanged] is called when the resolved value
     * changes, except for the initial one.
     */
    protected fun <T> themeable(initial: T, onChanged: (T) -> Unit = {}): ThemeableProperty<T> {
        return ThemeableProperty(this, initial) { _, new -> onChanged(new) }
    }

    /**
     * Called when the theme or the font scale changed, after the [themed] values were resolved
     * again. Cached values depending on them must be invalidated here.
     */
    open fun onThemeChanged() {
        invalidateMeasure()
    }

    //endregion

    //region Hierarchy

    /**
     * The parent container of this component. This is usually set when the component is added to a container.
     *
     * Usually the root component of the UI tree will have a null parent.
     */
    var parent: Container? = null
        set(value) {
            if (field == value) return
            field?.onChildDetached(this)
            field = value

            if (value == null) {
                background.onOwnerRemoved()
                bindingsOrNull?.release()
            }
            field?.onChildAttached(this)

            // Themed values are resolved on construction, before the component has a parent. If
            // it's attached under a different theme they must be resolved again with it.
            if (value != null && theme.isStale) {
                theme.reapply()
            }
        }

    private var bindingsOrNull: ComponentBindings? = null

    /**
     * What the component follows of longer-lived [com.reco1l.verktex.bindables.Bindable]s, released as it's
     * detached from its parent: `bindings.bind(processor.combo) { text = it.newValue.toString() }`.
     */
    val bindings: ComponentBindings
        get() = bindingsOrNull ?: ComponentBindings().also { bindingsOrNull = it }

    /**
     * Called when the component is attached to a parent.
     * This is usually called when the component is added to a container.
     */
    open fun onAttached() {}

    /**
     * Called when the component is detached from a parent.
     * This is usually called when the component is removed from a container.
     */
    open fun onDetached() {}

    /**
     * Removes this component from its parent container. If the component has no parent, this method
     * does nothing.
     */
    fun removeSelf() {
        parent?.minusAssign(this)
    }

    //endregion

    //region Invalidation

    /**
     * Whether the component's measurement is invalid and needs to be processed next frame.
     */
    var measureInvalid = true
        private set

    /**
     * Whether the component's transformations are invalid and needs to be processed next frame.
     */
    var transformationsInvalid = true
        private set

    /**
     * Marks this component's measure as invalid.
     */
    fun invalidateMeasure() {
        measureInvalid = true
        // The parent's size can depend on this component's one.
        parent?.invalidateMeasure()
    }

    // Whether the component must be laid out again even if its parent gives it the same bounds, see layout.
    private var layoutInvalid = true

    // Whether a descendant must be laid out again, so a component given the same bounds still lays out its children.
    internal var descendantLayoutInvalid = false

    // The bounds the parent gave in the last layout pass.
    private var lastAssignedBounds: Vec4? = null

    /**
     * Marks this component's layout as invalid: it's laid out again in the next pass even if its parent gives it
     * the same bounds and its measure didn't change, e.g. after a change of what places its children (a scroll).
     * Its measure being invalidated or changing invalidates it too.
     */
    fun invalidateLayout() {
        layoutInvalid = true

        // Up to the root whatever was flagged already, a component may have been moved since.
        var ancestor = parent
        while (ancestor != null) {
            ancestor.descendantLayoutInvalid = true
            ancestor = ancestor.parent
        }
    }

    /**
     * Marks this component's transformations as invalid.
     */
    fun invalidateTransformations() {
        transformationsInvalid = true
    }

    /**
     * Brings the transformations of this component up to date along with its ancestors', for drawing it outside
     * its parent's pass, see [Proxy]. Recalculating the topmost invalid one recalculates its descendants too.
     */
    internal fun validateTransformationChain() {
        var topmostInvalid: Component? = null
        var current: Component? = this

        while (current != null) {
            if (current.transformationsInvalid) {
                topmostInvalid = current
            }
            current = current.parent
        }

        if (topmostInvalid != null) {
            topmostInvalid.transformationsInvalid = false
            topmostInvalid.calculateTransformations()
        }
    }

    //endregion

    //region Layout

    /**
     * The bounds of the component after the last layout pass. This is the area that the component
     * will occupy in its parent's coordinate system.
     *
     * This is used for layout and rendering, and is updated during the [layout] method.
     */
    var bounds = Vec4.Zero
        protected set

    /**
     * The measured size of the component after the last measure pass.
     * This is the size that the component will use for layout and rendering.
     */
    var measuredSize = Vec2.Zero
        protected set

    /**
     * How the [padding] measures and places this component, see [PaddingLayout]. Kept while the padding
     * changes its sides alone.
     */
    internal var paddingLayout: PaddingLayout = PaddingLayout.Plain
        private set

    private val paddingProperty = themeable(Padding.Zero) {
        if (it.layoutKind != paddingLayout.kind) paddingLayout = it.createLayout()
        invalidateMeasure()
    }

    /**
     * The padding of the component, which can also make it cover its parent's padding
     * ([Padding.coverParentPadding]) or grow into the safe area ([Padding.extendIntoSafeArea]).
     *
     * Layouts read the space they keep around the content from [measurePadding] and
     * [layoutPadding], which include what these add.
     */
    var padding: Padding by paddingProperty

    /**
     * The padding the content kept in the last measure pass, in pixels as left, top, right and
     * bottom: the [padding]'s sides, plus what its behaviour adds, see [PaddingLayout.measurePadding].
     */
    var measurePadding = Vec4.Zero
        private set

    /**
     * The padding the content kept in the last layout pass, in pixels as left, top, right and
     * bottom: the [padding]'s sides, plus what its behaviour adds, e.g. the safe area on the sides
     * placed against it ([Padding.extendIntoSafeArea]).
     */
    var layoutPadding = Vec4.Zero
        private set

    private var lastMeasureConstraints: LayoutConstraints? = null

    /**
     * Measures the component with the given layout constraints. This method will call [onMeasure]
     * to perform the actual measurement.
     */
    fun measure(requestedConstraints: LayoutConstraints): Vec2 {
        val layout = paddingLayout
        val parentConstraints = adjustParentConstraints(layout.measureConstraints(this, requestedConstraints))
        val newMeasurePadding = layout.measurePadding(padding.toVec4())

        if (!measureInvalid && parentConstraints == lastMeasureConstraints && newMeasurePadding == measurePadding) {
            return measuredSize
        }

        measurePadding = newMeasurePadding

        // Reset before measuring, invalidations made meanwhile must trigger another pass.
        measureInvalid = false
        lastMeasureConstraints = parentConstraints

        // Measured again, its bounds and the places of its children may change.
        invalidateLayout()

        val ownConstraints = parentConstraints.resolve(width, height).limit(
            minWidth,
            maxWidth,
            minHeight,
            maxHeight,
            parentConstraints.availableWidth,
            parentConstraints.availableHeight
        )
        val contentConstraints = ownConstraints.shrink(measurePadding)

        val oldMeasuredSize = measuredSize

        val contentSize = onMeasure(parentConstraints, contentConstraints)
        val widthFactor = (width as? Dimension.ContentSizeFraction)?.factor ?: 1f
        val heightFactor = (height as? Dimension.ContentSizeFraction)?.factor ?: 1f

        measuredSize = ownConstraints.constrain(Vec2(contentSize.x * widthFactor, contentSize.y * heightFactor))

        if (oldMeasuredSize != measuredSize) {
            onSizeChanged()
        }

        return measuredSize
    }

    /**
     * Adjusts the constraints the parent measures this component with, after growing them by the
     * parent's padding when the [padding] covers it ([Padding.coverParentPadding]).
     */
    protected open fun adjustParentConstraints(constraints: LayoutConstraints) = constraints

    /**
     * Layouts the component within the given bounds. This method will call [onLayout] to perform
     * the actual layout of the component. The bounds are expected to be in the parent's coordinate system.
     */
    open fun layout(assignedBounds: Vec4) {
        // Nothing it's placed from changed: it keeps its bounds, only what asked below is laid out again. Paddings
        // with a behaviour are placed from more than the assigned bounds (the parent's padding, the safe area).
        if (!layoutInvalid && paddingLayout === PaddingLayout.Plain && assignedBounds == lastAssignedBounds) {
            if (descendantLayoutInvalid) {
                descendantLayoutInvalid = false
                onLayout(bounds)
                background.layout(this)
            }
            return
        }

        // Reset before laying out, invalidations made meanwhile must trigger another pass.
        layoutInvalid = false
        descendantLayoutInvalid = false
        lastAssignedBounds = assignedBounds

        val oldBounds = bounds
        val placement = paddingLayout.place(this, assignedBounds, placeInArea)

        layoutPadding = padding.toVec4() + placement.inset
        bounds = adjustBounds(placement.bounds)

        onLayout(bounds)
        background.layout(this)

        if (oldBounds != bounds) {
            // Calculated when it's next drawn, once, with its parent's: its children laid out above would otherwise
            // be calculated before their parent and again by it.
            invalidateTransformations()

            if (oldBounds.x != bounds.x || oldBounds.y != bounds.y) {
                onPositionChanged()
            }
        }
    }

    /**
     * Adjusts the bounds this component got from its measured size and the parent, before laying
     * out its content, after growing them over the parent's padding or into the safe area as the
     * [padding] says. They can grow past the measured size without moving the siblings.
     */
    protected open fun adjustBounds(bounds: Vec4) = bounds

    // Kept to not create a reference every layout pass.
    private val placeInArea: (Vec4) -> Vec4 = ::placeIn

    // Places the measured size of this component in the given area, as its anchor, origin and position say.
    private fun placeIn(area: Vec4): Vec4 {
        val left = area.x + area.width * anchor.x + x.resolve(area.width) - measuredSize.x * origin.x
        val top = area.y + area.height * anchor.y + y.resolve(area.height) - measuredSize.y * origin.y

        return Vec4(x = left, y = top, z = left + measuredSize.x, w = top + measuredSize.y)
    }

    /**
     * Called when the component needs to be measured. This is where the actual measurement logic of
     * the component should happen.
     *
     * The method receives the parent constraints and the content constraints, which are the
     * constraints after applying the padding.
     */
    protected open fun onMeasure(parentConstraints: LayoutConstraints, contentConstraints: LayoutConstraints): Vec2 {
        return contentConstraints.constrain(Vec2.Zero)
    }

    /**
     * Called when the component needs to be laid out. This is where the actual layout logic of
     * the component should happen.
     *
     * The method receives the bounds of the component in its parent's coordinate system.
     */
    protected open fun onLayout(bounds: Vec4) {}

    //endregion

    //region Drawing

    /**
     * Whether the component is visible. If false, the component will not be drawn.
     *
     * Being invisible does not mean that the component is removed from the layout, it will still
     * occupy space and be updated, as well it will still intercept input events.
     */
    var isVisible = true
        set(value) {
            if (field == value) return
            field = value
            invalidateMeasure()
        }

    /**
     * Whether this component must be drawn even when fully transparent, because it draws with a
     * blend mode that ignores the alpha (e.g. [com.reco1l.verktex.graphics.BlendMode.Opaque]).
     */
    protected open val drawsWhenTransparent: Boolean
        get() = false

    /**
     * The proxy drawing this component instead of its parent, see [Proxy]: its parent skips it while it's set.
     */
    internal var proxy: Proxy? = null

    /**
     * Calculates the component's transformations now if they're invalid, e.g. to read its [localToSceneMatrix]
     * before it's drawn.
     */
    protected fun validateTransformations() {
        if (transformationsInvalid) {
            transformationsInvalid = false
            calculateTransformations()
        }
    }

    // Whether the proxy is drawing this component, the only time it draws while it has one.
    internal var isDrawingThroughProxy = false

    /**
     * Whether the bounds of this component, transformed to scene space, overlap the given scene
     * rectangle. Anything drawn outside of the bounds is not considered.
     */
    open fun intersectsSceneRect(x: Float, y: Float, width: Float, height: Float): Boolean {
        validateTransformations()

        // The bounds of the transformed corners, computed from the matrix without transforming
        // each corner: every term of an affine transform reaches its extremes on its own.
        val m = localToSceneMatrix
        val ax = m.a * bounds.width
        val cy = m.c * bounds.height
        val bx = m.b * bounds.width
        val dy = m.d * bounds.height

        val minX = m.tx + min(0f, ax) + min(0f, cy)
        val maxX = m.tx + max(0f, ax) + max(0f, cy)
        val minY = m.ty + min(0f, bx) + min(0f, dy)
        val maxY = m.ty + max(0f, bx) + max(0f, dy)

        return minX <= x + width && maxX >= x && minY <= y + height && maxY >= y
    }

    /**
     * Called as [draw] starts, before anything of this component is drawn, its background included, e.g. for a
     * [Scene] to lay itself out.
     */
    protected open fun onPrepareDraw() {}

    /**
     * Draws the component using the given renderer. This method is responsible for setting up the
     * rendering context, applying transformations, and calling [onDraw] to perform the actual
     * drawing of the component.
     */
    fun draw(renderer: Renderer) {

        if (!isVisible) {
            return
        }

        onPrepareDraw()

        if (transformationsInvalid) {
            transformationsInvalid = false
            calculateTransformations()
        }

        // A proxied component is drawn by its proxy, at another point of the draw order.
        if (proxy != null && !isDrawingThroughProxy) {
            return
        }

        // The alpha is multiplied into everything drawn below, so a transparent component and its
        // children change no pixel but would still be filled and blended, e.g. a faded out
        // fullscreen sprite. The transformations above are kept current for hit testing.
        if (renderer.currentAlpha * alpha <= 0f && !drawsWhenTransparent) {
            return
        }

        renderer.pushMatrix(localToSceneMatrix)
        renderer.pushAlpha(alpha)

        val radius = radius
        val shadow = shadow
        if (shadow.isVisible && shadow.color.alpha > 0f) {
            val blur = shadow.blur.toPixels()

            renderer.pushBlendMode(shadow.blendMode)

            // Grown by the blur, so the soft edge fits around the component's shape.
            renderer.drawRect(
                x = -blur,
                y = shadow.offsetY.toPixels() - blur,
                width = bounds.width + blur * 2f,
                height = bounds.height + blur * 2f,
                color = shadow.color,
                // A negative border width tells the shader to cut the shape out.
                borderWidth = if (shadow.cutout) -1f else 0f,
                softness = blur,
                inset = blur,
                radiusTopLeft = radius.topLeft.toPixels(),
                radiusTopRight = radius.topRight.toPixels(),
                radiusBottomRight = radius.bottomRight.toPixels(),
                radiusBottomLeft = radius.bottomLeft.toPixels()
            )
            renderer.popBlendMode()
        }

        // The background is drawn before clipping, padding clipping must only affect the content.
        val background = background
        val border = border

        // A color is drawn with the border, a texture, a component or a blur under it.
        val fill = background.fill
        background.draw(renderer, this, radius)

        if (border.isVisible && border.blendMode != BlendMode.Alpha) {
            // The border is blended with the background, so it's drawn over it.
            if (fill.alpha > 0f) {
                drawBox(renderer, fill, Border.None, radius)
            }
            renderer.pushBlendMode(border.blendMode)
            drawBox(renderer, Color4.Transparent, border, radius)
            renderer.popBlendMode()
        } else if (fill.alpha > 0f || border.isVisible) {
            drawBox(renderer, fill, border, radius)
        }

        drawOverBackground(renderer)

        // A scissor is enough for a rectangle aligned to the screen, and costs nothing in the shaders.
        // Rounded corners, rotations and skews need the shaders' clip.
        var isShaderClipped = false
        val isClipped = clipping != ClipMode.Disabled && needsClipping()

        if (isClipped) {
            val area = clippingArea()
            val radii = clippingRadii()

            val x = area.x
            val y = area.y
            val width = (area.z - area.x).coerceAtLeast(0f)
            val height = (area.w - area.y).coerceAtLeast(0f)

            val isRounded = radii.x > 0f || radii.y > 0f || radii.z > 0f || radii.w > 0f
            val isAxisAligned = localToSceneMatrix.b == 0f && localToSceneMatrix.c == 0f

            if (isRounded || !isAxisAligned) {
                renderer.pushClip(x, y, width, height, radii)
                isShaderClipped = true
            } else {
                renderer.pushScissor(x, y, width, height)
            }
        }

        drawContent(renderer)

        // Debug outline
        if (isOutliningBoundaries) {
            renderer.drawRect(0f, 0f, bounds.width, bounds.height, Color4.Transparent, 1f, Color4.White, 0f)
        }

        if (isShaderClipped) {
            renderer.popClip()
        } else if (isClipped) {
            renderer.popScissor()
        }

        renderer.popAlpha()
        renderer.popMatrix()
    }

    private fun drawBox(renderer: Renderer, fill: Color4, border: Border, radius: CornerRadius) {
        renderer.drawRect(
            x = 0f,
            y = 0f,
            width = bounds.width,
            height = bounds.height,
            color = fill,
            borderWidth = border.width.toPixels(),
            radiusTopLeft = radius.topLeft.toPixels(),
            radiusTopRight = radius.topRight.toPixels(),
            radiusBottomRight = radius.bottomRight.toPixels(),
            radiusBottomLeft = radius.bottomLeft.toPixels(),
            borderTop = border.top,
            borderRight = border.right,
            borderBottom = border.bottom,
            borderLeft = border.left
        )
    }

    /**
     * Draws over the background and the border, under the content and outside the clipping, in
     * local space, e.g. a [StateHighlight].
     */
    protected open fun drawOverBackground(renderer: Renderer) {}

    /**
     * Whether something of the content could be cut by the [clipping] when it's enabled. A clip can't share the draw
     * commands of what's around it, so a component that knows its content fits skips it.
     */
    protected open fun needsClipping() = true

    /**
     * The rectangle the content is clipped to while [clipping] is enabled, in local space as its left, top,
     * right and bottom edges: the bounds, or the area inside the padding.
     */
    protected open fun clippingArea(): Vec4 {
        if (clipping == ClipMode.Padding) {
            val padding = layoutPadding
            return Vec4(
                x = padding.x,
                y = padding.y,
                z = bounds.width - padding.z,
                w = bounds.height - padding.w
            )
        }

        return Vec4(0f, 0f, bounds.width, bounds.height)
    }

    /**
     * The radius of the top left, top right, bottom right and bottom left corners of the area the
     * content is clipped to ([clippingArea]), in local space: the component's [radius], reduced by the
     * padding with [ClipMode.Padding] as the inner corners of a CSS border are.
     */
    protected open fun clippingRadii(): Vec4 {
        val radius = radius

        if (clipping != ClipMode.Padding) {
            return Vec4(
                radius.topLeft.toPixels(),
                radius.topRight.toPixels(),
                radius.bottomRight.toPixels(),
                radius.bottomLeft.toPixels()
            )
        }

        val padding = layoutPadding
        val left = padding.x
        val top = padding.y
        val right = padding.z
        val bottom = padding.w

        return Vec4(
            (radius.topLeft.toPixels() - max(left, top)).coerceAtLeast(0f),
            (radius.topRight.toPixels() - max(right, top)).coerceAtLeast(0f),
            (radius.bottomRight.toPixels() - max(right, bottom)).coerceAtLeast(0f),
            (radius.bottomLeft.toPixels() - max(left, bottom)).coerceAtLeast(0f)
        )
    }

    /**
     * Draws the component and its children by calling [onDraw]. Subclasses can wrap it to set up
     * render state around the drawing, see [Canvas].
     */
    protected open fun drawContent(renderer: Renderer) {
        onDraw(renderer)
    }

    /**
     * Called when the component needs to be drawn. This is where the actual rendering of the
     * component should happen.
     *
     * @param renderer The renderer to use for drawing.
     */
    protected abstract fun onDraw(renderer: Renderer)

    //endregion

    //region Animation

    /**
     * The clock pacing the transforms of this component and its children, see [Timing].
     */
    val timing = Timing(this)

    /**
     * The transforms of this component, created when the first one is added.
     */
    internal var transforms: TransformTracker? = null
        private set

    internal fun transformTracker() = transforms ?: TransformTracker().also { transforms = it }

    /**
     * Whether a transform is still running: a running one, or a kept one that hasn't ended yet, see [Transform].
     */
    val isAnimating: Boolean
        get() = transforms?.isAnimating(this) == true

    //endregion

    //region Update

    /**
     * Whether this component and its children stop updating, which freezes them in place.
     */
    var ignoreUpdate = false

    /**
     * Updates the component. This method is called every update cycle and is responsible for
     * updating the component's state.
     */
    fun update(clock: FrameClock) {
        if (ignoreUpdate) {
            return
        }

        PerformanceStats.profileUpdate(this) {
            timing.engineTime = clock.time
            theme.applyIfChanged()
            locale.applyIfChanged()
            interaction?.update()
            transforms?.update(this, clock.elapsedFrameTime)
            background.update(clock)
            onUpdate(clock)
        }
    }

    /**
     * Called when the component needs to be updated. This is where the actual update logic of the
     * component should happen.
     */
    protected open fun onUpdate(clock: FrameClock) {}

    //endregion

    //region Input

    open fun onInputEvent(event: InputEvent): Boolean {
        return claimHover(event)
    }

    /**
     * Claims a [HoverEvent] for this component if it's [Interactive] and [Interactive.isHoverable].
     * Components handling input themselves call it once their children didn't claim it.
     */
    protected fun claimHover(event: InputEvent): Boolean {
        if (event is HoverEvent && this is Interactive && isHoverable) {
            event.target = this
            return true
        }
        return false
    }

    /**
     * Whether the given point in scene (window) space is inside this component, as [containsLocalPoint] tells.
     */
    fun containsScenePoint(x: Float, y: Float): Boolean {
        val local = toLocalSpaceFromScene(x, y)
        return containsLocalPoint(local.x, local.y)
    }

    /**
     * Whether the given point in local space is inside this component: within its bounds by default. A component of
     * another shape narrows it to its shape, so presses and hover around it reach what's below, e.g. a component whose
     * bounds overlap a neighbour's.
     */
    open fun containsLocalPoint(x: Float, y: Float): Boolean {
        return x >= 0f && y >= 0f && x <= bounds.width && y <= bounds.height
    }

    //endregion

    //region Debugging

    /**
     * Adds the properties of this component the debug tools' inspector shows, see
     * [com.reco1l.verktex.ui.debug.DebugTools]. A subclass adds its own after calling this, in a section named
     * after it or in one of these.
     */
    open fun describe(properties: DebugProperties) = with(properties) {
        add("Type", this@Component::class.simpleName ?: "anonymous")
        add("Visible", isVisible)
        add("Parent", parent?.let { it::class.simpleName ?: "anonymous" })

        section("Layout") {
            add("Width", width)
            add("Height", height)
            minWidth?.let { add("Min width", it) }
            maxWidth?.let { add("Max width", it) }
            minHeight?.let { add("Min height", it) }
            maxHeight?.let { add("Max height", it) }
            add("Padding", padding)
            add("Measured size", measuredSize)
            add("Bounds", bounds)
            add("Measure invalid", measureInvalid)
        }

        section("Position") {
            add("X", x)
            add("Y", y)
            anchor("Anchor", anchor)
            anchor("Origin", origin)
            add("Translation X", translationX)
            add("Translation Y", translationY)
            add("Scene position", toSceneSpace(0f, 0f))
        }

        section("Transform") {
            add("Scale", Vec2(scaleX, scaleY))
            anchor("Scale origin", scaleOrigin)
            add("Rotation", rotationZ)
            if (rotationX != 0f || rotationY != 0f) add("Rotation X, Y", Vec2(rotationX, rotationY))
            anchor("Rotation origin", rotationOrigin)
            add("Skew", Vec2(skewX, skewY))
            anchor("Skew origin", skewOrigin)
        }

        section("Appearance") {
            add("Color", color)
            add("Alpha", alpha)
            add("Background", background)
            add("Border", border)
            add("Radius", radius)
            add("Shadow", shadow)
            add("Clipping", clipping)
        }

        section("State") {
            add("Animating", isAnimating)
            add("Running transforms", transforms?.runningCount ?: 0)
            add("Kept transforms", transforms?.keptCount ?: 0)
            add("Ignores updates", ignoreUpdate)
            add("Theme override", theme.override != null)
        }
    }

    /**
     * Adds the textures this component draws from, its children's aside, to [out]: what the debug tools count as
     * the users of a texture. A component drawing a texture itself (through [Renderer.drawTexture]) adds it.
     */
    open fun collectDrawnTextures(out: MutableCollection<Texture>) {
        (background as? Background.Texture)?.reference?.region?.let { out += it.texture }
    }

    //endregion

    companion object {
        /**
         * Whether the components drawn meanwhile are outlined as with the setting, e.g. the content
         * of the UI test browser's stage.
         */
        internal var isOutliningBoundaries = false
    }
}
