package app.cutwise.android.core.model

import kotlin.math.roundToLong

/**
 * Smart workshop dimension parser supporting:
 * - Metric & inline unit overrides: "1220", "122cm", "1.22m", "600mm"
 * - Fractional Imperial: "24 3/8", "24-3/8", "3/4\"", "24.375\""
 * - Feet & Inches: "2' 4 1/2\"", "2'4.5", "8ft"
 * - Simple inline arithmetic: "600 - 36", "24 1/2 / 2", "2440 - 2*18"
 */
object DimensionParser {

    fun parseOrNull(input: String, defaultUnit: UnitSystem): FixedLength? {
        val cleaned = input.trim()
        if (cleaned.isEmpty()) return null
        return try {
            val parser = ExprParser(cleaned, defaultUnit)
            val result = parser.parseExpression()
            parser.skipWhitespace()
            if (!parser.isAtEnd()) return null
            result
        } catch (_: Exception) {
            null
        }
    }

    private class ExprParser(
        private val src: String,
        private val defaultUnit: UnitSystem
    ) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        // expression := term (('+' | '-') term)*
        fun parseExpression(): FixedLength {
            var left = parseTerm()
            while (true) {
                skipWhitespace()
                if (isAtEnd()) break
                val op = src[pos]
                if (op == '+' || op == '-') {
                    pos++
                    val right = parseTerm()
                    left = if (op == '+') left + right else left - right
                } else {
                    break
                }
            }
            return left
        }

        // term := factor (('*' | '/' | '×') scalarOrLength)*
        // Note: Fraction slash like "3/8" is consumed inside parseAtom, whereas "24 1/2 / 2" has spaces around '/'
        private fun parseTerm(): FixedLength {
            var left = parseUnary()
            while (true) {
                skipWhitespace()
                if (isAtEnd()) break
                val op = src[pos]
                if (op == '*' || op == '×' || op == '/') {
                    pos++
                    skipWhitespace()
                    val scalar = parseScalarNumber()
                    left = if (op == '/') {
                        if (scalar == 0.0) throw IllegalArgumentException("Division by zero")
                        FixedLength((left.ticks.toDouble() / scalar).roundToLong())
                    } else {
                        FixedLength((left.ticks.toDouble() * scalar).roundToLong())
                    }
                } else {
                    break
                }
            }
            return left
        }

        private fun parseUnary(): FixedLength {
            skipWhitespace()
            if (!isAtEnd() && src[pos] == '-') {
                pos++
                return -parseUnary()
            }
            if (!isAtEnd() && src[pos] == '+') {
                pos++
                return parseUnary()
            }
            return parsePrimary()
        }

        private fun parsePrimary(): FixedLength {
            skipWhitespace()
            if (!isAtEnd() && src[pos] == '(') {
                pos++
                val inner = parseExpression()
                skipWhitespace()
                if (isAtEnd() || src[pos] != ')') throw IllegalArgumentException("Missing ')'")
                pos++
                return inner
            }
            return parseMeasurementAtom()
        }

        private fun parseScalarNumber(): Double {
            skipWhitespace()
            if (!isAtEnd() && src[pos] == '(') {
                pos++
                val inner = parseScalarNumber()
                skipWhitespace()
                if (!isAtEnd() && src[pos] == ')') pos++
                return inner
            }
            val num = readDecimalNumber() ?: throw IllegalArgumentException("Expected scalar")
            // Support scalar fraction like 1/2 without spaces
            val saved = pos
            if (!isAtEnd() && src[pos] == '/') {
                pos++
                val den = readDecimalNumber()
                if (den != null && den != 0.0) {
                    return num / den
                } else {
                    pos = saved
                }
            }
            return num
        }

        private fun parseMeasurementAtom(): FixedLength {
            skipWhitespace()
            val firstNum = readDecimalNumber()
                ?: throw IllegalArgumentException("Expected number at $pos")

            // Check for immediate fraction: e.g. "3/8"
            if (!isAtEnd() && src[pos] == '/') {
                pos++
                val den = readDecimalNumber() ?: throw IllegalArgumentException("Expected denominator")
                if (den == 0.0) throw IllegalArgumentException("Division by zero")
                val fracValue = firstNum / den
                return applyExplicitOrDefaultUnit(fracValue, forceImperialHint = true)
            }

            // Check for feet symbol immediately after first number: e.g., 2' 4 1/2" or 2'4.5" or 8ft
            val unitToken = peekUnitSuffix()
            if (unitToken == "'" || unitToken == "ft") {
                consumeUnitSuffix(unitToken)
                var total = FixedLength.fromFeet(firstNum)
                skipWhitespace()
                // Optional trailing inches part: e.g. 4 1/2" or 4.5" or 3/8"
                if (!isAtEnd() && (src[pos].isDigit() || src[pos] == '.')) {
                    val inchValue = parseInchesValueAfterFeet()
                    total += FixedLength.fromInches(inchValue)
                }
                return total
            }

            if (unitToken != null) {
                consumeUnitSuffix(unitToken)
                return convertExplicitUnit(firstNum, unitToken)
            }

            // Check for mixed fraction: e.g. "24 3/8" or "24-3/8"
            val savedPos = pos
            val mixedSep = consumeMixedFractionSeparator()
            if (mixedSep) {
                val fracNum = readDecimalNumber()
                if (fracNum != null && !isAtEnd() && src[pos] == '/') {
                    pos++
                    val fracDen = readDecimalNumber()
                    if (fracDen != null && fracDen != 0.0) {
                        val totalVal = firstNum + (fracNum / fracDen)
                        return applyExplicitOrDefaultUnit(totalVal, forceImperialHint = true)
                    }
                }
                // Roll back if it wasn't a mixed fraction (e.g. "600 - 36"!)
                pos = savedPos
            }

            // Plain number -> apply default unit (unless followed by explicit unit after spaces)
            return applyExplicitOrDefaultUnit(firstNum, forceImperialHint = false)
        }

        private fun parseInchesValueAfterFeet(): Double {
            val wholeOrNum = readDecimalNumber() ?: 0.0
            var inches = wholeOrNum
            if (!isAtEnd() && src[pos] == '/') {
                pos++
                val den = readDecimalNumber() ?: throw IllegalArgumentException("Bad fraction")
                if (den == 0.0) throw IllegalArgumentException("Zero denominator")
                inches = wholeOrNum / den
            } else {
                val saved = pos
                if (consumeMixedFractionSeparator()) {
                    val num = readDecimalNumber()
                    if (num != null && !isAtEnd() && src[pos] == '/') {
                        pos++
                        val den = readDecimalNumber()
                        if (den != null && den != 0.0) {
                            inches = wholeOrNum + (num / den)
                        } else {
                            pos = saved
                        }
                    } else {
                        pos = saved
                    }
                }
            }
            val suffix = peekUnitSuffix()
            if (suffix == "\"" || suffix == "in") {
                consumeUnitSuffix(suffix)
            }
            return inches
        }

        private fun consumeMixedFractionSeparator(): Boolean {
            if (isAtEnd()) return false
            if (src[pos] == '-') {
                // Only treat '-' as mixed fraction separator if NO space before it and digit immediately after
                if (pos + 1 < src.length && src[pos + 1].isDigit()) {
                    pos++
                    return true
                }
                return false
            }
            if (src[pos].isWhitespace()) {
                val start = pos
                skipWhitespace()
                if (!isAtEnd() && src[pos].isDigit()) {
                    return true
                }
                pos = start
            }
            return false
        }

        private fun applyExplicitOrDefaultUnit(value: Double, forceImperialHint: Boolean): FixedLength {
            val saved = pos
            skipWhitespace()
            val explicit = peekUnitSuffix()
            if (explicit != null) {
                consumeUnitSuffix(explicit)
                return convertExplicitUnit(value, explicit)
            }
            pos = saved
            if (forceImperialHint) {
                return FixedLength.fromInches(value)
            }
            return when (defaultUnit) {
                UnitSystem.MM -> FixedLength.fromMm(value)
                UnitSystem.CM -> FixedLength.fromCm(value)
                UnitSystem.M -> FixedLength.fromMeters(value)
                UnitSystem.INCH_FRACTIONAL,
                UnitSystem.INCH_DECIMAL,
                UnitSystem.FEET_INCH -> FixedLength.fromInches(value)
            }
        }

        private fun convertExplicitUnit(value: Double, token: String): FixedLength {
            return when (token) {
                "mm" -> FixedLength.fromMm(value)
                "cm" -> FixedLength.fromCm(value)
                "m" -> FixedLength.fromMeters(value)
                "\"", "in" -> FixedLength.fromInches(value)
                "'", "ft" -> FixedLength.fromFeet(value)
                else -> FixedLength.fromMm(value)
            }
        }

        private fun peekUnitSuffix(): String? {
            if (isAtEnd()) return null
            val remaining = src.substring(pos).lowercase()
            return when {
                remaining.startsWith("mm") && isUnitBoundary(pos + 2) -> "mm"
                remaining.startsWith("cm") && isUnitBoundary(pos + 2) -> "cm"
                remaining.startsWith("ft") && isUnitBoundary(pos + 2) -> "ft"
                remaining.startsWith("in") && isUnitBoundary(pos + 2) -> "in"
                remaining.startsWith("m") && isUnitBoundary(pos + 1) -> "m"
                remaining.startsWith("\"") -> "\""
                remaining.startsWith("'") -> "'"
                else -> null
            }
        }

        private fun isUnitBoundary(endIndex: Int): Boolean {
            if (endIndex >= src.length) return true
            return !src[endIndex].isLetter()
        }

        private fun consumeUnitSuffix(token: String) {
            pos += token.length
        }

        private fun readDecimalNumber(): Double? {
            val start = pos
            var hasDigit = false
            var hasDot = false
            while (pos < src.length) {
                val c = src[pos]
                if (c.isDigit()) {
                    hasDigit = true
                    pos++
                } else if (c == '.' && !hasDot) {
                    hasDot = true
                    pos++
                } else {
                    break
                }
            }
            if (!hasDigit) {
                pos = start
                return null
            }
            return src.substring(start, pos).toDoubleOrNull()
        }
    }
}
