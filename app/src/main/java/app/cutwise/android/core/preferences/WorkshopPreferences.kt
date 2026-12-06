package app.cutwise.android.core.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.cutwise.android.core.model.BlueprintThemeMode
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.ImperialPrecision
import app.cutwise.android.core.model.PaperSize
import app.cutwise.android.core.model.UnitSystem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.workshopDataStore: DataStore<Preferences> by preferencesDataStore(name = "cutwise_prefs")

data class WorkshopSettings(
    val defaultUnitSystem: UnitSystem = UnitSystem.MM,
    val defaultImperialPrecision: ImperialPrecision = ImperialPrecision.SIXTEENTH,
    val currencySymbol: String = "$",
    val defaultTaxPercent: Double = 0.0,
    val defaultKerfTicks: Long = FixedLength.fromMm(3.2).ticks,
    val defaultTrimTicks: Long = FixedLength.fromMm(10).ticks,
    val defaultMinOffcutWidthTicks: Long = FixedLength.fromMm(300).ticks,
    val defaultMinOffcutHeightTicks: Long = FixedLength.fromMm(200).ticks,
    val blueprintThemeMode: BlueprintThemeMode = BlueprintThemeMode.LIGHT_PAPER,
    val defaultPaperSize: PaperSize = PaperSize.A4,
    val pdfInkSaver: Boolean = true,
    val keepScreenAwakeInCutMode: Boolean = true
)

class WorkshopPreferencesRepository(private val context: Context) {

    private object Keys {
        val UNIT_SYSTEM = stringPreferencesKey("unit_system")
        val IMPERIAL_PRECISION = stringPreferencesKey("imperial_precision")
        val CURRENCY_SYMBOL = stringPreferencesKey("currency_symbol")
        val TAX_PERCENT = doublePreferencesKey("tax_percent")
        val DEFAULT_KERF = longPreferencesKey("default_kerf")
        val DEFAULT_TRIM = longPreferencesKey("default_trim")
        val MIN_OFFCUT_W = longPreferencesKey("min_offcut_w")
        val MIN_OFFCUT_H = longPreferencesKey("min_offcut_h")
        val BLUEPRINT_THEME = stringPreferencesKey("blueprint_theme")
        val PAPER_SIZE = stringPreferencesKey("paper_size")
        val PDF_INK_SAVER = booleanPreferencesKey("pdf_ink_saver")
        val KEEP_AWAKE = booleanPreferencesKey("keep_awake")
    }

    val settingsFlow: Flow<WorkshopSettings> = context.workshopDataStore.data.map { prefs ->
        WorkshopSettings(
            defaultUnitSystem = prefs[Keys.UNIT_SYSTEM]?.let {
                runCatching { UnitSystem.valueOf(it) }.getOrNull()
            } ?: UnitSystem.MM,
            defaultImperialPrecision = prefs[Keys.IMPERIAL_PRECISION]?.let {
                runCatching { ImperialPrecision.valueOf(it) }.getOrNull()
            } ?: ImperialPrecision.SIXTEENTH,
            currencySymbol = prefs[Keys.CURRENCY_SYMBOL] ?: "$",
            defaultTaxPercent = prefs[Keys.TAX_PERCENT] ?: 0.0,
            defaultKerfTicks = prefs[Keys.DEFAULT_KERF] ?: FixedLength.fromMm(3.2).ticks,
            defaultTrimTicks = prefs[Keys.DEFAULT_TRIM] ?: FixedLength.fromMm(10).ticks,
            defaultMinOffcutWidthTicks = prefs[Keys.MIN_OFFCUT_W] ?: FixedLength.fromMm(300).ticks,
            defaultMinOffcutHeightTicks = prefs[Keys.MIN_OFFCUT_H] ?: FixedLength.fromMm(200).ticks,
            blueprintThemeMode = prefs[Keys.BLUEPRINT_THEME]?.let {
                runCatching { BlueprintThemeMode.valueOf(it) }.getOrNull()
            } ?: BlueprintThemeMode.LIGHT_PAPER,
            defaultPaperSize = prefs[Keys.PAPER_SIZE]?.let {
                runCatching { PaperSize.valueOf(it) }.getOrNull()
            } ?: PaperSize.A4,
            pdfInkSaver = prefs[Keys.PDF_INK_SAVER] ?: true,
            keepScreenAwakeInCutMode = prefs[Keys.KEEP_AWAKE] ?: true
        )
    }

    suspend fun updateUnitSystem(unit: UnitSystem) {
        context.workshopDataStore.edit { it[Keys.UNIT_SYSTEM] = unit.name }
    }

    suspend fun updateImperialPrecision(precision: ImperialPrecision) {
        context.workshopDataStore.edit { it[Keys.IMPERIAL_PRECISION] = precision.name }
    }

    suspend fun updateCurrencyAndTax(symbol: String, taxPercent: Double) {
        context.workshopDataStore.edit {
            it[Keys.CURRENCY_SYMBOL] = symbol.ifBlank { "$" }
            it[Keys.TAX_PERCENT] = taxPercent.coerceIn(0.0, 50.0)
        }
    }

    suspend fun updateDefaultKerf(ticks: Long) {
        context.workshopDataStore.edit { it[Keys.DEFAULT_KERF] = ticks.coerceAtLeast(0L) }
    }

    suspend fun updateDefaultTrim(ticks: Long) {
        context.workshopDataStore.edit { it[Keys.DEFAULT_TRIM] = ticks.coerceAtLeast(0L) }
    }

    suspend fun updateDefaultMinOffcut(widthTicks: Long, heightTicks: Long) {
        context.workshopDataStore.edit {
            it[Keys.MIN_OFFCUT_W] = widthTicks.coerceAtLeast(0L)
            it[Keys.MIN_OFFCUT_H] = heightTicks.coerceAtLeast(0L)
        }
    }

    suspend fun updateBlueprintTheme(mode: BlueprintThemeMode) {
        context.workshopDataStore.edit { it[Keys.BLUEPRINT_THEME] = mode.name }
    }

    suspend fun updatePdfDefaults(paperSize: PaperSize, inkSaver: Boolean) {
        context.workshopDataStore.edit {
            it[Keys.PAPER_SIZE] = paperSize.name
            it[Keys.PDF_INK_SAVER] = inkSaver
        }
    }

    suspend fun updateKeepScreenAwake(enabled: Boolean) {
        context.workshopDataStore.edit { it[Keys.KEEP_AWAKE] = enabled }
    }
}
