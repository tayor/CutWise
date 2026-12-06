package app.cutwise.android.core.model

import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Exact fixed-point linear measurement stored as 64-bit signed integer ticks of 1/1600 mm (625 nm).
 *
 * Exact representations:
 * - 1 mm = 1,600 ticks (0.01 mm = 16 ticks)
 * - 1 inch = 40,640 ticks (1/64 inch = 635 ticks)
 * - 1 foot = 487,680 ticks
 *
 * Eliminates IEEE-754 floating-point drift across Metric and fractional Imperial conversions.
 */
@JvmInline
value class FixedLength(val ticks: Long) : Comparable<FixedLength> {

    operator fun plus(other: FixedLength): FixedLength = FixedLength(ticks + other.ticks)
    operator fun minus(other: FixedLength): FixedLength = FixedLength(ticks - other.ticks)
    operator fun times(factor: Int): FixedLength = FixedLength(ticks * factor)
    operator fun times(factor: Long): FixedLength = FixedLength(ticks * factor)
    operator fun div(divisor: Int): FixedLength = FixedLength(ticks / divisor)
    operator fun unaryMinus(): FixedLength = FixedLength(-ticks)

    override fun compareTo(other: FixedLength): Int = ticks.compareTo(other.ticks)

    fun coerceAtLeast(min: FixedLength): FixedLength = if (ticks < min.ticks) min else this
    fun coerceAtMost(max: FixedLength): FixedLength = if (ticks > max.ticks) max else this
    fun absValue(): FixedLength = FixedLength(abs(ticks))

    val isPositive: Boolean get() = ticks > 0L
    val isZero: Boolean get() = ticks == 0L
    val isNonNegative: Boolean get() = ticks >= 0L

    fun toMm(): Double = ticks.toDouble() / TICKS_PER_MM.toDouble()
    fun toCm(): Double = ticks.toDouble() / TICKS_PER_CM.toDouble()
    fun toMeters(): Double = ticks.toDouble() / TICKS_PER_M.toDouble()
    fun toInches(): Double = ticks.toDouble() / TICKS_PER_INCH.toDouble()
    fun toFeet(): Double = ticks.toDouble() / TICKS_PER_FOOT.toDouble()

    /**
     * Exact area in square millimeters using Double (safe up to enormous sheets).
     */
    fun areaSqMm(other: FixedLength): Double = toMm() * other.toMm()
    fun areaSqMeters(other: FixedLength): Double = toMeters() * other.toMeters()
    fun areaSqFeet(other: FixedLength): Double = toFeet() * other.toFeet()

    /**
     * Exact area in tick-squares using Double for heuristic comparisons without Long overflow.
     */
    fun areaTicksDouble(other: FixedLength): Double = ticks.toDouble() * other.ticks.toDouble()

    companion object {
        const val TICKS_PER_MM: Long = 1_600L
        const val TICKS_PER_CM: Long = 16_000L
        const val TICKS_PER_M: Long = 1_600_000L
        const val TICKS_PER_INCH: Long = 40_640L
        const val TICKS_PER_FOOT: Long = 487_680L
        const val TICKS_PER_64TH_INCH: Long = 635L

        val ZERO = FixedLength(0L)

        fun fromMm(mm: Double): FixedLength = FixedLength((mm * TICKS_PER_MM).roundToLong())
        fun fromMm(mm: Int): FixedLength = FixedLength(mm.toLong() * TICKS_PER_MM)
        fun fromCm(cm: Double): FixedLength = FixedLength((cm * TICKS_PER_CM).roundToLong())
        fun fromMeters(m: Double): FixedLength = FixedLength((m * TICKS_PER_M).roundToLong())
        fun fromInches(inches: Double): FixedLength = FixedLength((inches * TICKS_PER_INCH).roundToLong())
        fun fromFeet(feet: Double): FixedLength = FixedLength((feet * TICKS_PER_FOOT).roundToLong())
        fun fromSixtyFourths(sixtyFourths: Long): FixedLength = FixedLength(sixtyFourths * TICKS_PER_64TH_INCH)
        fun fromTicks(ticks: Long): FixedLength = FixedLength(ticks)

        fun min(a: FixedLength, b: FixedLength): FixedLength = if (a.ticks <= b.ticks) a else b
        fun max(a: FixedLength, b: FixedLength): FixedLength = if (a.ticks >= b.ticks) a else b
    }
}
