package app.cutwise.android

import app.cutwise.android.core.model.DimensionParser
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.ImperialPrecision
import app.cutwise.android.core.model.UnitFormatter
import app.cutwise.android.core.model.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DimensionParserAndFixedLengthTest {

    @Test
    fun fixedLengthExactMetricAndImperialTicks() {
        assertEquals(1600L, FixedLength.fromMm(1).ticks)
        assertEquals(16L, FixedLength.fromMm(0.01).ticks)
        assertEquals(40640L, FixedLength.fromInches(1.0).ticks)
        assertEquals(635L, FixedLength.fromSixtyFourths(1).ticks)
        assertEquals(FixedLength.fromInches(1.0).ticks, FixedLength.fromSixtyFourths(64).ticks)
        assertEquals(FixedLength.fromFeet(1.0).ticks, FixedLength.fromInches(12.0).ticks)
    }

    @Test
    fun dimensionParserHandlesFractionsFeetAndArithmetic() {
        val frac1 = DimensionParser.parseOrNull("24 3/8", UnitSystem.INCH_FRACTIONAL)
        assertNotNull(frac1)
        assertEquals(FixedLength.fromInches(24.375).ticks, frac1!!.ticks)

        val frac2 = DimensionParser.parseOrNull("24-3/8", UnitSystem.MM) // Explicit fraction still parses inches
        assertNotNull(frac2)
        assertEquals(FixedLength.fromInches(24.375).ticks, frac2!!.ticks)

        val ftIn = DimensionParser.parseOrNull("2' 4 1/2\"", UnitSystem.INCH_FRACTIONAL)
        assertNotNull(ftIn)
        assertEquals(FixedLength.fromInches(28.5).ticks, ftIn!!.ticks)

        val cmOverride = DimensionParser.parseOrNull("122cm", UnitSystem.MM)
        assertNotNull(cmOverride)
        assertEquals(FixedLength.fromMm(1220).ticks, cmOverride!!.ticks)

        val arithSub = DimensionParser.parseOrNull("600 - 36", UnitSystem.MM)
        assertNotNull(arithSub)
        assertEquals(FixedLength.fromMm(564).ticks, arithSub!!.ticks)

        val arithDiv = DimensionParser.parseOrNull("24 1/2 / 2", UnitSystem.INCH_FRACTIONAL)
        assertNotNull(arithDiv)
        assertEquals(FixedLength.fromInches(12.25).ticks, arithDiv!!.ticks)

        assertNull(DimensionParser.parseOrNull("not-a-size", UnitSystem.MM))
    }

    @Test
    fun unitFormatterRoundTripsFractionalAndFeetInches() {
        val len = FixedLength.fromInches(28.375)
        assertEquals("28 3/8\"", UnitFormatter.format(len, UnitSystem.INCH_FRACTIONAL, ImperialPrecision.SIXTEENTH))
        assertEquals("2' 4 3/8\"", UnitFormatter.format(len, UnitSystem.FEET_INCH, ImperialPrecision.SIXTEENTH))
        assertEquals("600 mm", UnitFormatter.format(FixedLength.fromMm(600), UnitSystem.MM))
    }
}
