package app.cutwise.android.core.model

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

enum class UnitSystem(val shortLabel: String, val displayName: String, val isImperial: Boolean) {
    MM("mm", "Millimeters (mm)", false),
    CM("cm", "Centimeters (cm)", false),
    M("m", "Meters (m)", false),
    INCH_FRACTIONAL("in", "Inches (Fractional)", true),
    INCH_DECIMAL("in", "Inches (Decimal)", true),
    FEET_INCH("ft-in", "Feet & Inches", true)
}

enum class ImperialPrecision(val denominator: Int, val label: String) {
    EIGHTH(8, "1/8\""),
    SIXTEENTH(16, "1/16\""),
    THIRTY_SECOND(32, "1/32\""),
    SIXTY_FOURTH(64, "1/64\"")
}

object UnitFormatter {

    fun format(
        length: FixedLength,
        unit: UnitSystem,
        precision: ImperialPrecision = ImperialPrecision.SIXTEENTH,
        includeUnitSuffix: Boolean = true
    ): String {
        val negative = length.ticks < 0L
        val absLength = length.absValue()
        val prefix = if (negative) "-" else ""

        val formatted = when (unit) {
            UnitSystem.MM -> {
                val mm = absLength.toMm()
                val text = formatTrimmedDecimal(mm, maxDecimals = 2)
                if (includeUnitSuffix) "$text mm" else text
            }
            UnitSystem.CM -> {
                val cm = absLength.toCm()
                val text = formatTrimmedDecimal(cm, maxDecimals = 2)
                if (includeUnitSuffix) "$text cm" else text
            }
            UnitSystem.M -> {
                val m = absLength.toMeters()
                val text = formatTrimmedDecimal(m, maxDecimals = 3)
                if (includeUnitSuffix) "$text m" else text
            }
            UnitSystem.INCH_DECIMAL -> {
                val inches = absLength.toInches()
                val text = formatTrimmedDecimal(inches, maxDecimals = 3)
                if (includeUnitSuffix) "$text\"" else text
            }
            UnitSystem.INCH_FRACTIONAL -> {
                formatFractionalInches(absLength, precision, includeUnitSuffix)
            }
            UnitSystem.FEET_INCH -> {
                formatFeetAndInches(absLength, precision)
            }
        }
        return "$prefix$formatted"
    }

    /**
     * Compact label for tight blueprint canvas callouts.
     */
    fun formatCompact(
        length: FixedLength,
        unit: UnitSystem,
        precision: ImperialPrecision = ImperialPrecision.SIXTEENTH
    ): String {
        return when (unit) {
            UnitSystem.MM -> formatTrimmedDecimal(length.toMm(), 1)
            UnitSystem.CM -> formatTrimmedDecimal(length.toCm(), 1)
            UnitSystem.M -> formatTrimmedDecimal(length.toMeters(), 2)
            UnitSystem.INCH_DECIMAL -> "${formatTrimmedDecimal(length.toInches(), 2)}\""
            UnitSystem.INCH_FRACTIONAL -> formatFractionalInches(length, precision, includeUnitSuffix = true)
            UnitSystem.FEET_INCH -> formatFeetAndInches(length, precision)
        }
    }

    fun formatDimensions2D(
        width: FixedLength,
        height: FixedLength,
        unit: UnitSystem,
        precision: ImperialPrecision = ImperialPrecision.SIXTEENTH
    ): String {
        val w = format(width, unit, precision, includeUnitSuffix = unit.isImperial)
        val h = format(height, unit, precision, includeUnitSuffix = true)
        return "$w × $h"
    }

    fun formatArea(
        sqMeters: Double,
        unit: UnitSystem
    ): String {
        return if (unit.isImperial) {
            val sqFeet = sqMeters * 10.7639104167
            String.format(Locale.US, "%.2f ft²", sqFeet)
        } else {
            String.format(Locale.US, "%.2f m²", sqMeters)
        }
    }

    fun formatLinearTotal(
        length: FixedLength,
        unit: UnitSystem
    ): String {
        return if (unit.isImperial) {
            String.format(Locale.US, "%.2f ft", length.toFeet())
        } else {
            String.format(Locale.US, "%.2f m", length.toMeters())
        }
    }

    fun formatCurrency(cents: Long, symbol: String): String {
        val negative = cents < 0
        val absCents = abs(cents)
        val dollars = absCents / 100
        val rem = absCents % 100
        val sign = if (negative) "-" else ""
        return String.format(Locale.US, "%s%s%d.%02d", sign, symbol, dollars, rem)
    }

    private fun formatFractionalInches(
        length: FixedLength,
        precision: ImperialPrecision,
        includeUnitSuffix: Boolean
    ): String {
        val denom = precision.denominator
        val totalParts = (length.toInches() * denom).roundToLong()
        val whole = totalParts / denom
        var rem = (totalParts % denom).toInt()
        val suffix = if (includeUnitSuffix) "\"" else ""

        if (rem == 0) return "$whole$suffix"
        val g = gcd(rem, denom)
        rem /= g
        val reducedDenom = denom / g
        return if (whole == 0L) {
            "$rem/$reducedDenom$suffix"
        } else {
            "$whole $rem/$reducedDenom$suffix"
        }
    }

    private fun formatFeetAndInches(
        length: FixedLength,
        precision: ImperialPrecision
    ): String {
        val denom = precision.denominator
        val totalParts = (length.toInches() * denom).roundToLong()
        val totalWholeInches = totalParts / denom
        var rem = (totalParts % denom).toInt()
        val feet = totalWholeInches / 12
        val inches = totalWholeInches % 12

        val fracStr = if (rem == 0) {
            ""
        } else {
            val g = gcd(rem, denom)
            "${rem / g}/${denom / g}"
        }

        val inchPart = when {
            inches == 0L && fracStr.isEmpty() -> if (feet == 0L) "0\"" else ""
            inches == 0L -> "$fracStr\""
            fracStr.isEmpty() -> "$inches\""
            else -> "$inches $fracStr\""
        }

        return when {
            feet == 0L -> inchPart
            inchPart.isEmpty() -> "$feet'"
            else -> "$feet' $inchPart"
        }
    }

    private fun formatTrimmedDecimal(value: Double, maxDecimals: Int): String {
        val pattern = "%.${maxDecimals}f"
        val raw = String.format(Locale.US, pattern, value)
        if (!raw.contains('.')) return raw
        return raw.trimEnd('0').trimEnd('.')
    }

    private fun gcd(a: Int, b: Int): Int {
        var x = abs(a)
        var y = abs(b)
        while (y != 0) {
            val t = x % y
            x = y
            y = t
        }
        return if (x == 0) 1 else x
    }
}
