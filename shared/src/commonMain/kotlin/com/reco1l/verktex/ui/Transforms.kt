package com.reco1l.verktex.ui

import kotlin.jvm.JvmOverloads
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.px
import com.reco1l.verktex.math.ColorInterpolation
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.ui.container.Container

/**
 * Called when a transform has finished.
 */
fun interface OnTransformFinished {
    operator fun invoke(component: Component)
}

/**
 * A float a transform can animate that isn't one of the properties of [Component], e.g. the opacity of a highlight or
 * the fraction of a size, see [Component.animate]. The instance identifies the property: a transform on it replaces
 * the ones on the same instance that started before.
 */
interface AnimatableFloat {
    var value: Float
}

/**
 * A color a transform can animate that isn't [Component.color], e.g. a background or a border, see
 * [Component.animateColor]. All four channels are animated. The instance identifies the property, as with
 * [AnimatableFloat].
 */
interface AnimatableColor {
    var value: Color4
}

/**
 * Creates an [AnimatableFloat] reading and writing through [get] and [set].
 */
inline fun animatableFloat(crossinline get: () -> Float, crossinline set: (Float) -> Unit) = object : AnimatableFloat {
    override var value: Float
        get() = get()
        set(value) = set(value)
}

/**
 * Creates an [AnimatableColor] reading and writing through [get] and [set].
 */
inline fun animatableColor(crossinline get: () -> Color4, crossinline set: (Color4) -> Unit) = object : AnimatableColor {
    override var value: Color4
        get() = get()
        set(value) = set(value)
}

/**
 * A single timed change of a property of a [Component]. Created by the transform functions such as [scaleTo], or by
 * a [TransformSequence], and applied by [Component.update] at the time of the component's clock
 * ([transformTime]).
 *
 * A transform is either:
 *
 * - **Running**, started relative to now ([Component.fadeTo], [transformSequence]): it starts from the value the
 *   property has when it starts, and is removed once it has finished. The latest one to start on a property replaces
 *   those that started before it, which are removed without calling their callbacks, so retargeting a running
 *   animation is just adding a new transform.
 * - **Kept**, placed at an absolute time ([transformsAt], [TransformSequence.at]): it's kept until the transforms of
 *   the component are cleared, and the state of its properties is computed from the time alone, so seeking and going
 *   back in time work. It starts from where the previous kept transform on the same property ends, see
 *   [transformsAt].
 */
class Transform internal constructor(internal val target: Component) {

    internal var kind = Kind.Delay
        private set

    internal var startTime = 0f
        private set

    private var duration = 0f
    private var easing = Easing.None

    internal var isKept = false
        private set

    // Bumped each time a kept transform is pooled, for whoever kept a reference to tell it's no longer the same.
    internal var generation = 0
        private set

    internal var endX = 0f
        private set
    internal var endY = 0f
        private set
    internal var endColor = Color4.White
        private set
    internal var endRGB = Colors.White
        private set

    internal var floatProperty: AnimatableFloat? = null
        private set
    internal var colorProperty: AnimatableColor? = null
        private set

    internal var startX = 0f
    internal var startY = 0f
    internal var startColor = Color4.White
    internal var startRGB = Colors.White

    private var hasStarted = false

    // Whether the value it starts from was given rather than taken from the property.
    internal var hasFixedStart = false
        private set

    internal var onFinished: OnTransformFinished? = null
        private set

    // Whether the callback of a kept transform was called, which is only once.
    internal var isCallbackCalled = false

    // How many times it plays, and every how many seconds it starts again, see loop.
    private var iterations = 1
    private var period = 0f

    internal val endTime
        get() = startTime + (iterations - 1) * period + duration

    internal val isLooped
        get() = iterations > 1 && period > 0f

    /**
     * When the iteration playing at [time] started, its start before the second iteration.
     */
    internal fun iterationStartAt(time: Float): Float {
        if (!isLooped || time <= startTime) {
            return startTime
        }
        return startTime + min(floor((time - startTime) / period), (iterations - 1).toFloat()) * period
    }

    internal val customProperty: Any?
        get() = floatProperty ?: colorProperty


    internal fun set(
        kind: Kind,
        startTime: Float,
        duration: Float,
        easing: Easing,
        isKept: Boolean,
        endX: Float = 0f,
        endY: Float = 0f,
        endColor: Color4 = Color4.White,
        floatProperty: AnimatableFloat? = null,
        colorProperty: AnimatableColor? = null,
        endRGB: Color3 = Colors.White,
    ): Transform {
        this.kind = kind
        this.startTime = startTime
        this.duration = duration
        this.easing = easing
        this.isKept = isKept
        this.endX = endX
        this.endY = endY
        this.endColor = endColor
        this.floatProperty = floatProperty
        this.colorProperty = colorProperty
        this.endRGB = endRGB
        hasStarted = false
        hasFixedStart = false
        onFinished = null
        isCallbackCalled = false
        iterations = 1
        period = 0f
        return this
    }

    /**
     * Makes it start from [x] (and [y], the second value of a scale, a translation or a position) instead of the value the
     * property has or the one the previous kept transform on it ends at.
     */
    internal fun startFrom(x: Float, y: Float = x) {
        startX = x
        startY = y
        hasFixedStart = true
    }

    /**
     * Makes a color transform start from [color] instead of the color the component has or the one the previous kept
     * transform on it ends at.
     */
    internal fun startFrom(color: Color3) {
        startRGB = color
        hasFixedStart = true
    }

    /**
     * Makes a custom color transform start from [color], see [startFrom].
     */
    internal fun startFrom(color: Color4) {
        startColor = color
        hasFixedStart = true
    }

    /**
     * Plays it [iterations] times, starting again every [period] seconds from its start, as osu!framework's `Loop`
     * (whose pause is [period] minus the duration). Between two iterations it holds its end value, and it ends once
     * the last one does.
     */
    fun loop(iterations: Int, period: Float): Transform {
        require(iterations >= 1) { "A transform plays at least once." }
        this.iterations = iterations
        this.period = period.coerceAtLeast(0f)
        if (isKept) target.transforms?.onKeptChanged()
        return this
    }

    /**
     * Forgets what it refers to, before it's pooled.
     */
    internal fun recycle() {
        generation++
        onFinished = null
        floatProperty = null
        colorProperty = null
    }


    /**
     * Sets the callback called when this transform has finished.
     */
    fun after(onFinished: OnTransformFinished): Transform {
        this.onFinished = onFinished
        return this
    }

    /**
     * Sets the easing of this transform.
     */
    fun eased(easing: Easing): Transform {
        this.easing = easing
        if (isKept) target.transforms?.onKeptChanged()
        return this
    }

    /**
     * Returns a sequence whose next transforms start when this one ends, kept as this one is.
     */
    fun then() = TransformSequence(target, endTime, isKept)


    /**
     * Whether [other], which started after this one, replaces it: it changes every property this one does.
     */
    internal fun isReplacedBy(other: Transform): Boolean {
        val custom = customProperty
        if (custom != null) {
            return custom === other.customProperty
        }
        val properties = kind.properties
        return properties != 0 && properties and other.kind.properties == properties
    }

    /**
     * Applies the properties of [mask] this transform changes at the given time.
     *
     * @return Whether it has finished.
     */
    internal fun apply(time: Float, mask: Int = ALL_PROPERTIES): Boolean {
        if (time < startTime) {
            return false
        }

        if (!isKept && !hasStarted) {
            captureStartValues()
            hasStarted = true
        }

        val hasEnded = time >= endTime

        // The time within the iteration playing, the last one once they all started.
        val localTime = time - (iterationStartAt(time) - startTime)

        val progress = if (duration <= 0f || localTime >= startTime + duration) {
            1f
        } else {
            easing.interpolate((localTime - startTime) / duration).coerceIn(0f, 1f)
        }

        applyProgress(progress, mask)
        return hasEnded
    }

    /**
     * Applies the value at the given eased [progress], 0 being the value it starts from, even without a duration.
     */
    internal fun applyProgress(progress: Float, mask: Int = ALL_PROPERTIES) {
        when (kind) {
            Kind.Delay -> Unit
            Kind.Scale -> {
                if (mask and SCALE_X != 0) target.scaleX = lerp(startX, endX, progress)
                if (mask and SCALE_Y != 0) target.scaleY = lerp(startY, endY, progress)
            }
            Kind.ScaleX -> target.scaleX = lerp(startX, endX, progress)
            Kind.ScaleY -> target.scaleY = lerp(startX, endX, progress)
            Kind.Alpha -> target.alpha = lerp(startX, endX, progress)
            Kind.Rotation -> target.rotationZ = lerp(startX, endX, progress)
            Kind.TranslationX -> target.translationX = lerp(startX, endX, progress).px
            Kind.TranslationY -> target.translationY = lerp(startX, endX, progress).px
            Kind.Translation -> {
                if (mask and TRANSLATION_X != 0) target.translationX = lerp(startX, endX, progress).px
                if (mask and TRANSLATION_Y != 0) target.translationY = lerp(startY, endY, progress).px
            }
            Kind.PositionX -> target.x = lerp(startX, endX, progress).px
            Kind.PositionY -> target.y = lerp(startX, endX, progress).px
            Kind.Position -> {
                if (mask and POSITION_X != 0) target.x = lerp(startX, endX, progress).px
                if (mask and POSITION_Y != 0) target.y = lerp(startY, endY, progress).px
            }
            Kind.Width -> target.width = lerp(startX, endX, progress).px
            Kind.Height -> target.height = lerp(startX, endX, progress).px
            Kind.Color -> target.color = ColorInterpolation.colorAt(progress, startRGB, endRGB, 0f, 1f)
            Kind.CustomFloat -> floatProperty!!.value = lerp(startX, endX, progress)
            Kind.CustomColor -> colorProperty!!.value = ColorInterpolation.colorAt(progress, startColor, endColor, 0f, 1f)
        }
    }

    /**
     * Takes the values it starts from now if it already started, e.g. when it retargets a running animation: the
     * transform it replaces would otherwise move them further before this one is first applied.
     */
    internal fun startIfDue(time: Float) {
        if (!hasStarted && time >= startTime) {
            captureStartValues()
            hasStarted = true
        }
    }

    private fun captureStartValues() {
        if (hasFixedStart) {
            return
        }
        when (kind) {
            Kind.Delay -> Unit
            Kind.Scale -> {
                startX = target.scaleX
                startY = target.scaleY
            }
            Kind.ScaleX -> startX = target.scaleX
            Kind.ScaleY -> startX = target.scaleY
            Kind.Alpha -> startX = target.alpha
            Kind.Rotation -> startX = target.rotationZ
            Kind.TranslationX -> startX = target.translationX.resolve(target.bounds.width)
            Kind.TranslationY -> startX = target.translationY.resolve(target.bounds.height)
            Kind.Translation -> {
                startX = target.translationX.resolve(target.bounds.width)
                startY = target.translationY.resolve(target.bounds.height)
            }
            Kind.PositionX -> startX = target.position.x
            Kind.PositionY -> startX = target.position.y
            Kind.Position -> {
                startX = target.position.x
                startY = target.position.y
            }
            Kind.Width -> startX = target.currentWidth()
            Kind.Height -> startX = target.currentHeight()
            Kind.Color -> startRGB = target.color
            Kind.CustomFloat -> startX = floatProperty!!.value
            Kind.CustomColor -> startColor = colorProperty!!.value
        }
    }

    /**
     * Whether the given property of a two-property kind is held in [startY] and [endY].
     */
    internal fun isSecondValue(property: Int) =
        (kind == Kind.Scale && property == SCALE_Y) || (kind == Kind.Translation && property == TRANSLATION_Y) ||
                (kind == Kind.Position && property == POSITION_Y)

    private fun lerp(start: Float, end: Float, progress: Float) = start + (end - start) * progress


    // The properties of the component each kind changes, as bits, to know which transforms replace which.
    internal enum class Kind(val properties: Int) {
        Delay(0),
        Scale(SCALE_X or SCALE_Y),
        ScaleX(SCALE_X),
        ScaleY(SCALE_Y),
        Alpha(ALPHA),
        Rotation(ROTATION),
        TranslationX(TRANSLATION_X),
        TranslationY(TRANSLATION_Y),
        Translation(TRANSLATION_X or TRANSLATION_Y),
        PositionX(POSITION_X),
        PositionY(POSITION_Y),
        Position(POSITION_X or POSITION_Y),
        Width(WIDTH),
        Height(HEIGHT),
        Color(COLOR),
        CustomFloat(0),
        CustomColor(0)
    }

    internal companion object {
        const val SCALE_X = 1
        const val SCALE_Y = 1 shl 1
        const val ALPHA = 1 shl 2
        const val ROTATION = 1 shl 3
        const val TRANSLATION_X = 1 shl 4
        const val TRANSLATION_Y = 1 shl 5
        const val POSITION_X = 1 shl 6
        const val POSITION_Y = 1 shl 7
        const val WIDTH = 1 shl 8
        const val HEIGHT = 1 shl 9
        const val COLOR = 1 shl 10

        // The float properties, those but the color.
        const val FLOAT_PROPERTY_COUNT = 10
        const val ALL_PROPERTIES = (1 shl 11) - 1
    }
}


/**
 * The transforms of a [Component].
 */
internal class TransformTracker {

    // The time of the engine clock, which restarts when no transforms are left. A custom clock is used as it is.
    private var accumulatedTime = 0f

    // The running transforms, sorted by start time, those starting at the same time in the order they were added.
    private val transforms = ArrayList<Transform>()

    // The kept transforms, in the order they were added: the latest added that has started wins on a property.
    private val kept = ArrayList<Transform>()

    // Kept transforms given back by clear, reused by obtain.
    private val freeKept = ArrayList<Transform>()

    private val finished = ArrayList<Transform>()

    private var backgroundColor: AnimatableColor? = null

    /**
     * The color of [target]'s background as a property, the same one each time: it's what tells which transforms
     * animate it.
     */
    fun backgroundColorOf(target: Component): AnimatableColor = backgroundColor ?: animatableColor(
        get = { (target.background as? Background.Color)?.color ?: Color4.Transparent },
        set = { target.background = Background.Color(it) }
    ).also { backgroundColor = it }

    private val dueCallbacks = ArrayList<OnTransformFinished>()

    private val appliedCustom = ArrayList<Any>()

    // The transform applying each property, and when its iteration playing started, see applyLatestStarted.
    private val winnerIndex = IntArray(PROPERTY_COUNT)
    private val winnerStart = FloatArray(PROPERTY_COUNT)
    private val customWinnerIndex = ArrayList<Int>()
    private val customWinnerStart = ArrayList<Float>()

    // The transforms added while recording, see recordAdded.
    private var recording: ArrayList<Transform>? = null

    // The value each property ends at after the kept transforms added so far, for the next one to start from.
    private var chainedProperties = 0
    private val chainedValues = FloatArray(Transform.FLOAT_PROPERTY_COUNT)
    private var chainedRGB = Colors.White
    private var chainedCustom: HashMap<Any, Any>? = null

    // Changes whenever the kept transforms do, see applyKeptIfChanged.
    private var keptVersion = 0

    // The version, the time and the end of the kept transforms they were last applied with.
    private var appliedVersion = -1
    private var appliedTime = Float.NaN
    private var appliedKeptEnd = Float.NaN

    /**
     * Called when a kept transform was added, removed or changed, so they're applied again.
     */
    fun onKeptChanged() {
        keptVersion++
    }


    /**
     * The current time for the transforms of [target], in seconds.
     */
    fun currentTime(target: Component) = target.timing.active?.time ?: accumulatedTime

    /**
     * A transform to set and add, reused from the pool if it will be kept.
     */
    fun obtain(target: Component, isKept: Boolean): Transform =
        if (isKept) freeKept.removeLastOrNull() ?: Transform(target) else Transform(target)

    fun add(transform: Transform): Transform {
        if (transform.isKept) {
            chain(transform)
            kept.add(transform)
            keptVersion++
        } else {
            var index = transforms.size
            while (index > 0 && transforms[index - 1].startTime > transform.startTime) {
                index--
            }
            transforms.add(index, transform)
            transform.startIfDue(currentTime(transform.target))
        }
        recording?.add(transform)
        return transform
    }

    /**
     * Makes a kept transform start from where the previous kept one on its property ends, or from the current value.
     */
    private fun chain(transform: Transform) {
        val target = transform.target

        when (transform.kind) {
            Transform.Kind.Delay -> Unit

            Transform.Kind.Color -> {
                if (!transform.hasFixedStart) {
                    transform.startRGB = if (chainedProperties and Transform.COLOR != 0) chainedRGB else target.color
                }
                chainedRGB = transform.endRGB
                chainedProperties = chainedProperties or Transform.COLOR
            }

            Transform.Kind.CustomFloat -> {
                val property = transform.floatProperty!!
                val custom = chainedCustom ?: HashMap<Any, Any>().also { chainedCustom = it }
                if (!transform.hasFixedStart) {
                    transform.startX = custom[property] as Float? ?: property.value
                }
                custom[property] = transform.endX
            }

            Transform.Kind.CustomColor -> {
                val property = transform.colorProperty!!
                val custom = chainedCustom ?: HashMap<Any, Any>().also { chainedCustom = it }
                if (!transform.hasFixedStart) {
                    transform.startColor = custom[property] as Color4? ?: property.value
                }
                custom[property] = transform.endColor
            }

            else -> {
                var properties = transform.kind.properties
                while (properties != 0) {
                    val property = properties.takeLowestOneBit()
                    val index = property.countTrailingZeroBits()
                    val isSecond = transform.isSecondValue(property)

                    if (!transform.hasFixedStart) {
                        val start = if (chainedProperties and property != 0) chainedValues[index] else currentValue(target, property)
                        if (isSecond) transform.startY = start else transform.startX = start
                    }

                    chainedValues[index] = if (isSecond) transform.endY else transform.endX
                    chainedProperties = chainedProperties or property
                    properties = properties and property.inv()
                }
            }
        }
    }

    private fun currentValue(target: Component, property: Int) = when (property) {
        Transform.SCALE_X -> target.scaleX
        Transform.SCALE_Y -> target.scaleY
        Transform.ALPHA -> target.alpha
        Transform.ROTATION -> target.rotationZ
        Transform.TRANSLATION_X -> target.translationX.resolve(target.bounds.width)
        Transform.TRANSLATION_Y -> target.translationY.resolve(target.bounds.height)
        Transform.POSITION_X -> target.position.x
        Transform.POSITION_Y -> target.position.y
        Transform.WIDTH -> target.currentWidth()
        Transform.HEIGHT -> target.currentHeight()
        else -> 0f
    }

    val hasTransforms
        get() = transforms.isNotEmpty() || kept.isNotEmpty()

    /**
     * How many running transforms there are.
     */
    val runningCount: Int
        get() = transforms.size

    /**
     * How many kept transforms there are, ended or not.
     */
    val keptCount: Int
        get() = kept.size

    /**
     * Whether a transform is still running: a running one, or a kept one not ended yet.
     */
    fun isAnimating(target: Component): Boolean {
        if (transforms.isNotEmpty()) {
            return true
        }
        val time = currentTime(target)
        for (i in kept.indices) {
            if (time < kept[i].endTime) {
                return true
            }
        }
        return false
    }

    /**
     * The time the last transform ends at, [Float.NEGATIVE_INFINITY] if there's none.
     */
    fun endTime(): Float {
        var end = Float.NEGATIVE_INFINITY
        for (i in transforms.indices) {
            end = maxOf(end, transforms[i].endTime)
        }
        for (i in kept.indices) {
            end = maxOf(end, kept[i].endTime)
        }
        return end
    }

    /**
     * Removes every transform, without calling their callbacks. Kept transforms are pooled for the next ones.
     */
    fun clear() {
        transforms.clear()

        for (i in kept.indices) {
            kept[i].recycle()
        }
        freeKept.addAll(kept)
        kept.clear()
        keptVersion++

        chainedProperties = 0
        chainedCustom?.clear()
    }

    /**
     * Runs [block] and returns the transforms it added.
     */
    fun recordAdded(block: () -> Unit): List<Transform> {
        val previous = recording
        val added = ArrayList<Transform>()
        recording = added
        try {
            block()
        } finally {
            recording = previous
        }
        previous?.addAll(added)
        return added
    }

    /**
     * Removes [cancelled] if they're still there, without calling their callbacks. Each is only removed if its
     * generation is still the one given, a kept transform being reused once pooled.
     */
    fun cancel(cancelled: List<Transform>, generations: IntArray) {
        var removedKept = false

        for (i in cancelled.indices) {
            val transform = cancelled[i]
            if (transform.generation != generations[i]) {
                continue
            }
            if (transform.isKept) {
                removedKept = kept.remove(transform) || removedKept
            } else {
                transforms.remove(transform)
            }
        }

        if (removedKept) {
            keptVersion++
            rebuildChain()
        }
    }

    // The next kept transform on a property starts from where the remaining ones end, or from its current value.
    private fun rebuildChain() {
        chainedProperties = 0
        chainedCustom?.clear()

        for (i in kept.indices) {
            val transform = kept[i]

            when (transform.kind) {
                Transform.Kind.Delay -> Unit
                Transform.Kind.Color -> {
                    chainedRGB = transform.endRGB
                    chainedProperties = chainedProperties or Transform.COLOR
                }
                Transform.Kind.CustomFloat -> {
                    val custom = chainedCustom ?: HashMap<Any, Any>().also { chainedCustom = it }
                    custom[transform.floatProperty!!] = transform.endX
                }
                Transform.Kind.CustomColor -> {
                    val custom = chainedCustom ?: HashMap<Any, Any>().also { chainedCustom = it }
                    custom[transform.colorProperty!!] = transform.endColor
                }
                else -> {
                    var properties = transform.kind.properties
                    while (properties != 0) {
                        val property = properties.takeLowestOneBit()
                        chainedValues[property.countTrailingZeroBits()] =
                            if (transform.isSecondValue(property)) transform.endY else transform.endX
                        chainedProperties = chainedProperties or property
                        properties = properties and property.inv()
                    }
                }
            }
        }
    }

    fun update(target: Component, elapsedTime: Float) {
        if (transforms.isEmpty() && kept.isEmpty()) {
            accumulatedTime = 0f
            return
        }

        accumulatedTime += elapsedTime

        val time = currentTime(target)

        if (transforms.isNotEmpty()) {
            updateRunning(target, time)
        }

        // After the running ones: a property with kept transforms is theirs.
        if (kept.isNotEmpty()) {
            applyKeptIfChanged(time)
            callKeptCallbacks(target, time)
        }
    }

    // The kept transforms set the same values as when they were last applied, unchanged since, at the same time
    // (a paused clock) or after they all ended: they're not applied again. Running transforms may have changed a
    // property of theirs meanwhile, they're always applied again then.
    private fun applyKeptIfChanged(time: Float) {
        if (keptVersion == appliedVersion && transforms.isEmpty() &&
            (time == appliedTime || time >= appliedKeptEnd && appliedTime >= appliedKeptEnd)
        ) {
            return
        }

        applyKept(time)

        var keptEnd = Float.NEGATIVE_INFINITY
        for (i in kept.indices) {
            keptEnd = maxOf(keptEnd, kept[i].endTime)
        }

        appliedVersion = keptVersion
        appliedTime = time
        appliedKeptEnd = keptEnd
    }

    private fun applyKept(time: Float) {
        appliedCustom.clear()

        var applied = if (kept.any { it.isLooped }) applyLatestStarted(time) else applyLatestAdded(time)

        // Properties whose first transform didn't start yet are held at the value it starts from.
        for (i in kept.indices) {
            val transform = kept[i]

            val custom = transform.customProperty
            if (custom != null) {
                if (appliedCustom.none { it === custom }) {
                    appliedCustom.add(custom)
                    transform.applyProgress(0f)
                }
                continue
            }

            val properties = transform.kind.properties and applied.inv()
            if (properties != 0) {
                applied = applied or properties
                transform.applyProgress(0f, properties)
            }
        }
    }

    // On each property, the latest added that already started applies. Returns the properties applied.
    private fun applyLatestAdded(time: Float): Int {
        var applied = 0

        for (i in kept.indices.reversed()) {
            val transform = kept[i]
            if (transform.startTime > time) {
                continue
            }

            val custom = transform.customProperty
            if (custom != null) {
                if (appliedCustom.none { it === custom }) {
                    appliedCustom.add(custom)
                    transform.apply(time)
                }
                continue
            }

            val properties = transform.kind.properties and applied.inv()
            if (properties != 0) {
                applied = applied or properties
                transform.apply(time, properties)
            }
        }
        return applied
    }

    // With looped transforms, as osu!framework: on each property, the one whose iteration playing started last
    // applies, the latest added among those starting together. Returns the properties applied.
    private fun applyLatestStarted(time: Float): Int {
        winnerIndex.fill(-1)
        customWinnerIndex.clear()
        customWinnerStart.clear()

        for (i in kept.indices) {
            val transform = kept[i]
            if (transform.startTime > time) {
                continue
            }
            val start = transform.iterationStartAt(time)

            val custom = transform.customProperty
            if (custom != null) {
                val index = appliedCustom.indexOfFirst { it === custom }
                if (index < 0) {
                    appliedCustom.add(custom)
                    customWinnerIndex.add(i)
                    customWinnerStart.add(start)
                } else if (start >= customWinnerStart[index]) {
                    customWinnerIndex[index] = i
                    customWinnerStart[index] = start
                }
                continue
            }

            var properties = transform.kind.properties
            while (properties != 0) {
                val property = properties.takeLowestOneBit()
                val bit = property.countTrailingZeroBits()
                if (winnerIndex[bit] < 0 || start >= winnerStart[bit]) {
                    winnerIndex[bit] = i
                    winnerStart[bit] = start
                }
                properties = properties and property.inv()
            }
        }

        var applied = 0
        for (bit in 0 until PROPERTY_COUNT) {
            val index = winnerIndex[bit]
            if (index >= 0) {
                kept[index].apply(time, 1 shl bit)
                applied = applied or (1 shl bit)
            }
        }
        for (i in customWinnerIndex.indices) {
            kept[customWinnerIndex[i]].apply(time)
        }
        return applied
    }

    private fun callKeptCallbacks(target: Component, time: Float) {
        for (i in kept.indices) {
            val transform = kept[i]
            val callback = transform.onFinished

            if (callback != null && !transform.isCallbackCalled && time >= transform.endTime) {
                transform.isCallbackCalled = true
                dueCallbacks.add(callback)
            }
        }

        if (dueCallbacks.isEmpty()) {
            return
        }

        // Called once the list is consistent, they can add or clear transforms.
        val callbacks = dueCallbacks.toTypedArray()
        dueCallbacks.clear()
        for (callback in callbacks) {
            callback(target)
        }
    }

    /**
     * Brings the running transforms to their end at once, one end after another in the order they're reached, as
     * updates reaching each end would: each finished one sets its end value and calls its callback, and those its
     * callbacks add are finished too. The kept ones, which follow the time, are left as they are.
     */
    fun finishRunning(target: Component) {
        // Bounded in case callbacks keep adding transforms.
        for (step in 0 until MAX_FINISH_STEPS) {
            if (transforms.isEmpty()) {
                return
            }

            var nextEnd = Float.POSITIVE_INFINITY
            for (i in transforms.indices) {
                nextEnd = min(nextEnd, transforms[i].endTime)
            }

            updateRunning(target, max(nextEnd, currentTime(target)))
        }
    }

    private fun updateRunning(target: Component, time: Float) {
        // Callbacks can add transforms starting right away, which are applied in the same frame. Bounded in case
        // callbacks keep adding transforms that finish at once.
        for (pass in 0 until MAX_PASSES) {
            // In start order, so the latest one to start wins where they overlap, and one that ended
            // before the next on its property started applies its end value first, for the next to
            // start from it.
            for (i in transforms.indices) {
                val transform = transforms[i]
                if (transform.apply(time)) {
                    finished.add(transform)
                }
            }

            // Before the finished ones are removed, which still replace those started before them.
            removeReplaced(time)

            if (finished.isEmpty()) {
                return
            }

            // Replaced ones are gone already, they had not reached their end when replaced.
            finished.retainAll(transforms.toSet())
            transforms.removeAll(finished.toSet())

            // Called once the list is consistent, they can add or clear transforms.
            val count = transforms.size
            for (i in finished.indices) {
                finished[i].onFinished?.invoke(target)
            }
            finished.clear()

            if (transforms.size <= count) {
                return
            }
        }
    }

    // Removes the started running transforms that a transform started after them replaces, kept ones included.
    private fun removeReplaced(time: Float) {
        var i = transforms.size - 1
        while (i >= 0) {
            val transform = transforms[i]

            if (transform.startTime <= time && (isReplacedByRunning(i, time) || isReplacedByKept(transform, time))) {
                transforms.removeAt(i)
            }
            i--
        }
    }

    private fun isReplacedByRunning(index: Int, time: Float): Boolean {
        val transform = transforms[index]
        for (j in index + 1 until transforms.size) {
            val other = transforms[j]
            // One that ended before the other started just finished, its callback is called.
            if (other.startTime <= time && other.startTime < transform.endTime && transform.isReplacedBy(other)) {
                return true
            }
        }
        return false
    }

    private fun isReplacedByKept(transform: Transform, time: Float): Boolean {
        for (i in kept.indices) {
            val other = kept[i]
            if (other.startTime <= time && other.startTime >= transform.startTime && other.startTime < transform.endTime && transform.isReplacedBy(other)) {
                return true
            }
        }
        return false
    }

    private companion object {
        const val MAX_PASSES = 4

        // The most ends finishRunning brings the running transforms to, see it.
        const val MAX_FINISH_STEPS = 1000

        // The properties of the component transforms change, the color included.
        const val PROPERTY_COUNT = Transform.FLOAT_PROPERTY_COUNT + 1
    }
}


/**
 * A group of transforms on the same [Component], placed at a cursor: transforms added one after another start at the
 * same time, use [then] or [delay] to make the next ones wait.
 *
 * A sequence started relative to now ([transformSequence], [Transform.then]) adds running transforms. One placed at an
 * absolute time ([transformsAt], or once [at] is called) adds kept transforms, which stay until the transforms of the
 * component are cleared so that going back in time works, see [Transform].
 */
class TransformSequence internal constructor(
    private val target: Component,
    private var cursor: Float,
    private var isAbsolute: Boolean,
) {

    /**
     * The time the sequence started at on the clock of the component: now for one started relative to now, the given
     * time for one placed at an absolute time. See [fromStart].
     */
    val startTime = cursor

    // The time the transforms added since the sequence started, or since the last at, end at.
    private var chainEnd = cursor

    private var last: Transform? = null

    // The transform added last, which from and loop change.
    private var lastAdded: Transform? = null


    private fun add(
        kind: Transform.Kind,
        duration: Float,
        easing: Easing,
        x: Float = 0f,
        y: Float = 0f,
        color: Color4 = Color4.White,
        floatProperty: AnimatableFloat? = null,
        colorProperty: AnimatableColor? = null,
        rgb: Color3 = Colors.White,
        from: Float = Float.NaN,
    ): TransformSequence {
        val tracker = target.transformTracker()
        val transform = tracker.obtain(target, isAbsolute)
            .set(kind, cursor, duration, easing, isAbsolute, x, y, color, floatProperty, colorProperty, rgb)

        if (!from.isNaN()) {
            transform.startFrom(from)
        }
        tracker.add(transform)
        if (kind != Transform.Kind.Delay) {
            lastAdded = transform
        }

        chainEnd = maxOf(chainEnd, transform.endTime)

        val currentLast = last
        if (currentLast == null || transform.endTime >= currentLast.endTime) {
            last = transform
        }
        return this
    }


    /**
     * Makes the next transforms start at the given time on the clock of the component, and the sequence add kept
     * transforms, see [Transform].
     */
    fun at(time: Float): TransformSequence {
        cursor = time
        chainEnd = time
        last = null
        lastAdded = null
        isAbsolute = true
        return this
    }

    /**
     * Makes the next transforms start at [startTime], alongside the first ones, keeping the kind of transforms the
     * sequence adds (unlike [at], which makes them kept), e.g. `fadeIn(0.1f).then(0.5f).fadeOut(0.2f)` then
     * `fromStart().scaleTo(1.2f, 0.8f)`.
     */
    fun fromStart(): TransformSequence {
        cursor = startTime
        chainEnd = startTime
        last = null
        return this
    }

    /**
     * Makes the next transforms start [duration] seconds after the current position of the sequence.
     */
    fun delay(duration: Float): TransformSequence {
        add(Transform.Kind.Delay, duration, Easing.None)
        cursor += duration
        return this
    }

    /**
     * Makes the next transforms start once all the previous ones, since the sequence started or the last [at], have
     * ended.
     */
    fun then(): TransformSequence {
        cursor = chainEnd
        return this
    }

    /**
     * Makes the next transforms start [delay] seconds after all the previous ones, since the sequence started or the
     * last [at], have ended.
     */
    fun then(delay: Float): TransformSequence {
        cursor = chainEnd + delay
        return this
    }

    /**
     * Calls [onFinished] once the previous transforms, since the sequence started or the last [at], have ended. On a
     * kept sequence it's called once, not again if time goes back and passes it again.
     */
    fun after(onFinished: OnTransformFinished): TransformSequence {
        val currentLast = last
        if (currentLast == null || currentLast.onFinished != null) {
            val position = cursor
            cursor = chainEnd
            add(Transform.Kind.Delay, 0f, Easing.None)
            cursor = position
        }
        last!!.after(onFinished)
        return this
    }


    /**
     * Makes the transform added last start from [x] (and [y], the second value of a [scaleTo], a [translateTo] or a [moveTo]), whatever
     * the property's value or the end of the previous kept transform on it, e.g. `translateToX(100f, 1f).from(0f)`.
     */
    @JvmOverloads
    fun from(x: Float, y: Float = x): TransformSequence {
        lastAddedTransform().startFrom(x, y)
        return this
    }

    /**
     * Makes the [colorTo] added last start from [color], see [from].
     */
    fun from(color: Color3): TransformSequence {
        lastAddedTransform().startFrom(color)
        return this
    }

    /**
     * Makes the [animateColor] added last start from [color], see [from].
     */
    fun from(color: Color4): TransformSequence {
        lastAddedTransform().startFrom(color)
        return this
    }

    /**
     * Plays the transform added last [iterations] times, starting again every [period] seconds, see [Transform.loop].
     */
    fun loop(iterations: Int, period: Float): TransformSequence {
        val transform = lastAddedTransform()
        transform.loop(iterations, period)
        chainEnd = maxOf(chainEnd, transform.endTime)

        val currentLast = last
        if (currentLast == null || transform.endTime >= currentLast.endTime) {
            last = transform
        }
        return this
    }

    private fun lastAddedTransform() = checkNotNull(lastAdded) { "No transform was added to the sequence." }

    @JvmOverloads
    fun scaleTo(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.Scale, duration, easing, value, value)

    @JvmOverloads
    fun scaleXTo(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.ScaleX, duration, easing, value)

    @JvmOverloads
    fun scaleYTo(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.ScaleY, duration, easing, value)

    @JvmOverloads
    fun fadeTo(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.Alpha, duration, easing, value)

    @JvmOverloads
    fun fadeIn(duration: Float = 0f, easing: Easing = Easing.None) = fadeTo(1f, duration, easing)

    @JvmOverloads
    fun fadeOut(duration: Float = 0f, easing: Easing = Easing.None) = fadeTo(0f, duration, easing)

    /**
     * Fades in starting from [from], whatever the alpha was before.
     */
    @JvmOverloads
    fun fadeInFrom(from: Float, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.Alpha, duration, easing, 1f, from = from)

    /**
     * Changes the component's position ([Component.x] and [Component.y]), laying it out again, see [Component.moveTo].
     */
    @JvmOverloads
    fun moveTo(x: Float, y: Float, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.Position, duration, easing, x, y)

    @JvmOverloads
    fun moveToX(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.PositionX, duration, easing, value)

    @JvmOverloads
    fun moveToY(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.PositionY, duration, easing, value)

    @JvmOverloads
    fun widthTo(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.Width, duration, easing, value)

    @JvmOverloads
    fun heightTo(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.Height, duration, easing, value)

    /**
     * Moves the component from where it's laid out ([Component.translationX] and [Component.translationY]).
     */
    @JvmOverloads
    fun translateTo(x: Float, y: Float, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.Translation, duration, easing, x, y)

    @JvmOverloads
    fun translateToX(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.TranslationX, duration, easing, value)

    @JvmOverloads
    fun translateToY(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.TranslationY, duration, easing, value)

    @JvmOverloads
    fun rotateTo(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.Rotation, duration, easing, value)

    /**
     * Changes the component's [Component.color]. Its alpha is changed by [fadeTo].
     */
    @JvmOverloads
    fun colorTo(color: Color3, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.Color, duration, easing, rgb = color)

    @JvmOverloads
    fun colorTo(red: Float, green: Float, blue: Float, duration: Float = 0f, easing: Easing = Easing.None) =
        colorTo(Color3(red, green, blue), duration, easing)

    /**
     * Changes the color of the component's background, see [Component.backgroundColorTo].
     */
    @JvmOverloads
    fun backgroundColorTo(color: Color4, duration: Float = 0f, easing: Easing = Easing.None) =
        animateColor(target.transformTracker().backgroundColorOf(target), color, duration, easing)

    @JvmOverloads
    fun animate(property: AnimatableFloat, value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.CustomFloat, duration, easing, value, floatProperty = property)

    @JvmOverloads
    fun animateColor(property: AnimatableColor, color: Color4, duration: Float = 0f, easing: Easing = Easing.None) =
        add(Transform.Kind.CustomColor, duration, easing, color = color, colorProperty = property)
}


private fun Component.addTransform(
    kind: Transform.Kind,
    duration: Float,
    easing: Easing,
    x: Float = 0f,
    y: Float = 0f,
    color: Color4 = Color4.White,
    floatProperty: AnimatableFloat? = null,
    colorProperty: AnimatableColor? = null,
    rgb: Color3 = Colors.White,
): Transform {
    val tracker = transformTracker()
    val transform = tracker.obtain(this, false)
        .set(kind, tracker.currentTime(this), duration, easing, false, x, y, color, floatProperty, colorProperty, rgb)
    return tracker.add(transform)
}

/**
 * The time the transforms of this component are placed at, in seconds: the time of its clock ([Component.timing]),
 * or for a component paced by the engine's, a time that starts over whenever it has no transforms.
 */
val Component.transformTime: Float
    get() = transforms?.currentTime(this) ?: timing.active?.time ?: 0f

/**
 * Creates a group of running transforms starting after [delay] seconds, see [TransformSequence]. A negative delay
 * makes them start in the past, as if they were already running.
 */
inline fun Component.transformSequence(delay: Float = 0f, block: TransformSequence.() -> Unit): TransformSequence {
    return newTransformSequence(delay).apply(block)
}

/**
 * An empty group of running transforms starting after [delay] seconds to add them to, what [transformSequence] calls
 * its block with, e.g. for Java: `TransformsKt.newTransformSequence(box, 0.5f).fadeIn(0.2f).then().scaleTo(1.1f)`.
 */
@JvmOverloads
fun Component.newTransformSequence(delay: Float = 0f): TransformSequence {
    return TransformSequence(this, transformTracker().currentTime(this) + delay, false)
}

/**
 * Creates a group of kept transforms starting at [time] on the clock of this component ([transformTime]), see
 * [TransformSequence]. They stay until the transforms are cleared, and the component's state is computed from the
 * time alone, so seeking and going back in time work:
 *
 * ```
 * circle.transformsAt(hitTime - preempt) { fadeIn(fadeInDuration) }
 * circle.transformsAt(hitTime) { fadeOut(0.2f).scaleTo(1.5f, 0.2f, Easing.OutQuad) }
 * ```
 *
 * Each kept transform starts from where the previous kept one on the same property ends, in the order they were
 * added, or from the property's current value if it's the first: add those of a property in chronological order.
 * Where several have started, the latest added applies, and before the first one on a property starts, the property
 * is held at the value it starts from.
 */
inline fun Component.transformsAt(time: Float, block: TransformSequence.() -> Unit = {}): TransformSequence {
    return newAbsoluteSequence(time).apply(block)
}

/**
 * Creates a group of kept transforms starting now, see [transformsAt].
 */
inline fun Component.transformsNow(block: TransformSequence.() -> Unit = {}): TransformSequence {
    return newAbsoluteSequence(transformTime).apply(block)
}

/**
 * An empty group of kept transforms starting at [time] to add them to, what [transformsAt] calls its block with, e.g.
 * for Java.
 */
fun Component.newAbsoluteSequence(time: Float): TransformSequence {
    return TransformSequence(this, time, true)
}

/**
 * Animates [Component.scale] to [value], in seconds.
 */
@JvmOverloads
fun Component.scaleTo(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
    addTransform(Transform.Kind.Scale, duration, easing, value, value)

/**
 * Animates [Component.scaleX] to [value], in seconds.
 */
@JvmOverloads
fun Component.scaleXTo(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
    addTransform(Transform.Kind.ScaleX, duration, easing, value)

/**
 * Animates [Component.scaleY] to [value], in seconds.
 */
@JvmOverloads
fun Component.scaleYTo(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
    addTransform(Transform.Kind.ScaleY, duration, easing, value)

/**
 * Animates [Component.alpha] to [value], in seconds.
 */
@JvmOverloads
fun Component.fadeTo(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
    addTransform(Transform.Kind.Alpha, duration, easing, value)

/**
 * Animates [Component.alpha] to 1, in seconds.
 */
@JvmOverloads
fun Component.fadeIn(duration: Float = 0f, easing: Easing = Easing.None) = fadeTo(1f, duration, easing)

/**
 * Animates [Component.alpha] to 0, in seconds.
 */
@JvmOverloads
fun Component.fadeOut(duration: Float = 0f, easing: Easing = Easing.None) = fadeTo(0f, duration, easing)

/**
 * Animates the position of the component ([Component.x] and [Component.y]) to the given pixel values, in seconds. It's
 * laid out again as it moves: what only changes how it's drawn (a shake, a slide in) is [translateTo]'s.
 */
@JvmOverloads
fun Component.moveTo(x: Float, y: Float, duration: Float = 0f, easing: Easing = Easing.None) =
    addTransform(Transform.Kind.Position, duration, easing, x, y)

/**
 * Animates [Component.x] to the given pixel value, in seconds, see [moveTo].
 */
@JvmOverloads
fun Component.moveToX(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
    addTransform(Transform.Kind.PositionX, duration, easing, value)

/**
 * Animates [Component.y] to the given pixel value, in seconds, see [moveTo].
 */
@JvmOverloads
fun Component.moveToY(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
    addTransform(Transform.Kind.PositionY, duration, easing, value)

/**
 * Animates [Component.width] to the given pixel value, in seconds, from the one it was laid out with if it isn't fixed.
 */
@JvmOverloads
fun Component.widthTo(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
    addTransform(Transform.Kind.Width, duration, easing, value)

/**
 * Animates [Component.height] to the given pixel value, in seconds, from the one it was laid out with if it isn't fixed.
 */
@JvmOverloads
fun Component.heightTo(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
    addTransform(Transform.Kind.Height, duration, easing, value)

/**
 * Animates the color of the component's background, a [Background.Color], in seconds. Any other background is replaced
 * by one of a color, starting transparent.
 */
@JvmOverloads
fun Component.backgroundColorTo(color: Color4, duration: Float = 0f, easing: Easing = Easing.None) =
    animateColor(transformTracker().backgroundColorOf(this), color, duration, easing)

private fun Component.currentWidth() = (width as? Dimension.Fixed)?.toPixels() ?: bounds.width

private fun Component.currentHeight() = (height as? Dimension.Fixed)?.toPixels() ?: bounds.height

/**
 * Animates [Component.translationX] and [Component.translationY] to the given pixel values, in seconds.
 */
@JvmOverloads
fun Component.translateTo(x: Float, y: Float, duration: Float = 0f, easing: Easing = Easing.None) =
    addTransform(Transform.Kind.Translation, duration, easing, x, y)

/**
 * Animates [Component.translationX] to the given pixel value, in seconds.
 */
@JvmOverloads
fun Component.translateToX(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
    addTransform(Transform.Kind.TranslationX, duration, easing, value)

/**
 * Animates [Component.translationY] to the given pixel value, in seconds.
 */
@JvmOverloads
fun Component.translateToY(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
    addTransform(Transform.Kind.TranslationY, duration, easing, value)

/**
 * Animates [Component.rotationZ] to [value] degrees, in seconds.
 */
@JvmOverloads
fun Component.rotateTo(value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
    addTransform(Transform.Kind.Rotation, duration, easing, value)

/**
 * Animates [Component.color] to [color], in seconds. Its [Component.alpha] is animated by [fadeTo].
 */
@JvmOverloads
fun Component.colorTo(color: Color3, duration: Float = 0f, easing: Easing = Easing.None) =
    addTransform(Transform.Kind.Color, duration, easing, rgb = color)

/**
 * Animates a [property] that isn't one of the component's own to [value], in seconds, on the clock of this component.
 */
@JvmOverloads
fun Component.animate(property: AnimatableFloat, value: Float, duration: Float = 0f, easing: Easing = Easing.None) =
    addTransform(Transform.Kind.CustomFloat, duration, easing, value, floatProperty = property)

/**
 * Animates a color [property] that isn't [Component.color] to [color], all four channels, in seconds.
 */
@JvmOverloads
fun Component.animateColor(property: AnimatableColor, color: Color4, duration: Float = 0f, easing: Easing = Easing.None) =
    addTransform(Transform.Kind.CustomColor, duration, easing, color = color, colorProperty = property)

/**
 * Does nothing for [duration] seconds. Useful to run code later through [Transform.after].
 */
fun Component.delay(duration: Float) = addTransform(Transform.Kind.Delay, duration, Easing.None)

/**
 * Removes all the transforms of this component, running and kept, leaving its properties at their current values.
 * Their callbacks are not called. Kept transforms are pooled, so a pooled component can be given new ones without
 * allocating.
 */
fun Component.clearTransforms() {
    transforms?.clear()
}

/**
 * Brings the running transforms of this component to their end at once, as AndEngine's (and osu!droid's)
 * `finishModifiers`: in the order they end, each sets its end value and calls its callback, and the transforms the
 * callbacks add are finished too. Kept transforms, whose values follow the time, are left as they are.
 */
fun Component.finishTransforms() {
    transforms?.finishRunning(this)
}

/**
 * The time the last transform of this component ends at, running or kept, [Float.NEGATIVE_INFINITY] if it has none.
 */
fun Component.transformsEndTime(): Float = transforms?.endTime() ?: Float.NEGATIVE_INFINITY

/**
 * The time the last transform of this component and its descendants ends at, see [transformsEndTime], or
 * [Float.NEGATIVE_INFINITY] when none has one. E.g. the end of everything a hit object and its pieces play, to end
 * its lifetime with, as osu!lazer's `LatestTransformEndTime`.
 */
fun Component.latestTransformEndTime(): Float {
    var end = transformsEndTime()

    if (this is Container) {
        for (i in 0 until childCount) {
            end = maxOf(end, this[i].latestTransformEndTime())
        }
    }
    return end
}

/**
 * Clears the transforms of this component and gives back the defaults of what they change: the alpha, the color, the
 * scale, the rotation and the translation. For a pooled component, before it's used again, so nothing of its last
 * use is drawn. Its descendants are left as they are: a component resets its own parts.
 */
fun Component.resetAnimatedState() {
    clearTransforms()
    color = Colors.White
    alpha = 1f
    scaleX = 1f
    scaleY = 1f
    rotationZ = 0f
    translationX = 0f.px
    translationY = 0f.px
}


/**
 * The transforms one animation of a component started, e.g. expanding or collapsing it. Running it again cancels those
 * still running or waiting, without calling their callbacks, and leaves the other transforms of the component alone:
 *
 * ```
 * private val expansion = transitionSlot()
 *
 * var isExpanded by Delegates.observable(false) { _, _, expanded ->
 *     expansion.run { rotateTo(if (expanded) 0f else 180f, 0.2f, Easing.OutQuint) }
 * }
 * ```
 */
class TransitionSlot internal constructor(private val target: Component) {

    private var running: List<Transform> = emptyList()

    // The generation of each of running when it was added, see Transform.generation.
    private var generations = IntArray(0)

    /**
     * Cancels what the previous run started and runs [block], whose transforms this slot then tracks.
     */
    fun run(block: Component.() -> Unit) {
        val tracker = target.transformTracker()
        tracker.cancel(running, generations)
        running = tracker.recordAdded { target.block() }
        generations = IntArray(running.size) { running[it].generation }
    }

    /**
     * Cancels what the last run started, leaving the properties at their current values.
     */
    fun cancel() {
        target.transforms?.cancel(running, generations)
        running = emptyList()
        generations = IntArray(0)
    }
}

/**
 * Creates a [TransitionSlot] for an animation of this component.
 */
fun Component.transitionSlot() = TransitionSlot(this)
