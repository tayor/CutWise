package app.cutwise.android.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.cutwise.android.core.model.DimensionParser
import app.cutwise.android.core.model.FixedLength
import app.cutwise.android.core.model.ImperialPrecision
import app.cutwise.android.core.model.UnitFormatter
import app.cutwise.android.core.model.UnitSystem
import app.cutwise.android.ui.theme.MonoDimensionSmall

/**
 * Smart workshop dimension field accepting Metric ("600 - 36", "122cm"),
 * fractional Imperial ("24 3/8", "2' 4 1/2\""), and inline arithmetic.
 */
@Composable
fun DimensionTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    unitSystem: UnitSystem,
    imperialPrecision: ImperialPrecision,
    modifier: Modifier = Modifier,
    allowZero: Boolean = false,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: (() -> Unit)? = null,
    testTagName: String = "dimension_input"
) {
    val parsed: FixedLength? = remember(value, unitSystem) {
        DimensionParser.parseOrNull(value, unitSystem)
    }
    val isValid = parsed != null && (if (allowZero) parsed.isNonNegative else parsed.isPositive)
    val showError = value.isNotBlank() && !isValid

    Column(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text("$label (${unitSystem.shortLabel})") },
            singleLine = true,
            isError = showError,
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = app.cutwise.android.ui.theme.JetBrainsMonoFontFamily),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (unitSystem.isImperial) KeyboardType.Ascii else KeyboardType.Text,
                imeAction = imeAction
            ),
            keyboardActions = KeyboardActions(
                onNext = { onImeAction?.invoke() },
                onDone = { onImeAction?.invoke() }
            ),
            supportingText = {
                when {
                    showError -> Text(
                        text = if (allowZero) "Enter a valid non-negative measurement" else "Enter a valid positive measurement",
                        color = MaterialTheme.colorScheme.error
                    )
                    parsed != null && value.isNotBlank() -> {
                        val formatted = UnitFormatter.format(parsed, unitSystem, imperialPrecision)
                        val alt = if (unitSystem.isImperial) {
                            UnitFormatter.format(parsed, UnitSystem.MM, imperialPrecision)
                        } else {
                            UnitFormatter.format(parsed, UnitSystem.INCH_FRACTIONAL, imperialPrecision)
                        }
                        Text(
                            text = "= $formatted ($alt)",
                            style = MonoDimensionSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    else -> {
                        val hint = if (unitSystem.isImperial) "e.g. 24 3/8 or 2' 4 1/2\"" else "e.g. 600 or 600 - 36"
                        Text(text = hint, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTagName)
        )
    }
}
