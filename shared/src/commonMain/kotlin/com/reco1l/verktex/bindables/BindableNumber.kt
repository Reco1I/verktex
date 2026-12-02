package com.reco1l.verktex.bindables

/**
 * A [Bindable] number kept within [minValue] and [maxValue].
 */
open class BindableNumber<T>(default: T, val minValue: T, val maxValue: T) : Bindable<T>(default)
    where T : Number, T : Comparable<T> {

    init {
        require(minValue <= maxValue) { "The minimum ($minValue) is greater than the maximum ($maxValue)." }
    }

    override fun coerce(value: T): T = when {
        value < minValue -> minValue
        value > maxValue -> maxValue
        else -> value
    }

    override fun getBoundCopy(): BindableNumber<T> = BindableNumber(default, minValue, maxValue).also { it.bindTo(this) }
}

/**
 * A [BindableNumber] of [Int]s.
 */
class BindableInt(default: Int = 0, minValue: Int = Int.MIN_VALUE, maxValue: Int = Int.MAX_VALUE) :
    BindableNumber<Int>(default, minValue, maxValue)

/**
 * A [BindableNumber] of [Long]s.
 */
class BindableLong(default: Long = 0, minValue: Long = Long.MIN_VALUE, maxValue: Long = Long.MAX_VALUE) :
    BindableNumber<Long>(default, minValue, maxValue)

/**
 * A [BindableNumber] of [Float]s.
 */
class BindableFloat(
    default: Float = 0f,
    minValue: Float = -Float.MAX_VALUE,
    maxValue: Float = Float.MAX_VALUE
) : BindableNumber<Float>(default, minValue, maxValue)

/**
 * A [BindableNumber] of [Double]s.
 */
class BindableDouble(
    default: Double = 0.0,
    minValue: Double = -Double.MAX_VALUE,
    maxValue: Double = Double.MAX_VALUE
) : BindableNumber<Double>(default, minValue, maxValue)
