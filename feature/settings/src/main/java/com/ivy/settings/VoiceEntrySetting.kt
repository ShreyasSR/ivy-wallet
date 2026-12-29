package com.ivy.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ivy.data.voice.GeminiKeyStore
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.ui.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.roundToInt

private const val MillisPerSecond = 1000f
private val DelayRange =
    GeminiKeyStore.MIN_CANCEL_MILLIS.toFloat()..GeminiKeyStore.MAX_CANCEL_MILLIS.toFloat()

@HiltViewModel
class VoiceKeyViewModel @Inject constructor(
    private val keyStore: GeminiKeyStore
) : ViewModel() {
    var enabled by mutableStateOf(keyStore.hasKey())
        private set

    var months by mutableStateOf(keyStore.activeMonths)
        private set

    var cancelMillis by mutableStateOf(keyStore.cancelMillis)
        private set

    fun refresh() {
        cancelMillis = keyStore.cancelMillis
        months = keyStore.activeMonths
        enabled = keyStore.hasKey()
    }

    /** A blank key keeps the stored one. */
    fun save(apiKey: String, activeMonths: Int, delayMillis: Int) {
        keyStore.cancelMillis = delayMillis
        if (apiKey.isNotBlank()) keyStore.save(apiKey)
        keyStore.activeMonths = activeMonths
        refresh()
    }

    fun remove() {
        keyStore.remove()
        refresh()
    }
}

@Composable
fun VoiceEntrySetting(modifier: Modifier = Modifier) {
    val viewModel: VoiceKeyViewModel = viewModel()
    var dialogVisible by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(UI.shapes.r4)
            .background(UI.colors.medium)
            .clickable {
                viewModel.refresh()
                dialogVisible = true
            }
            .testTag("voice_entry")
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Text(
            text = stringResource(R.string.voice_entry),
            style = UI.typo.b2.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Bold)
        )
        Text(
            text = stringResource(
                if (viewModel.enabled) R.string.voice_entry_on else R.string.voice_entry_off
            ),
            style = UI.typo.nB2.style(color = UI.colors.gray)
        )
    }

    if (dialogVisible) {
        ApiKeyDialog(
            enabled = viewModel.enabled,
            months = viewModel.months,
            cancelMillis = viewModel.cancelMillis,
            onSave = { apiKey, months, delayMillis ->
                viewModel.save(apiKey, months, delayMillis)
                dialogVisible = false
            },
            onRemove = {
                viewModel.remove()
                dialogVisible = false
            },
            dismiss = { dialogVisible = false }
        )
    }
}

@Composable
private fun ApiKeyDialog(
    enabled: Boolean,
    months: Int,
    cancelMillis: Int,
    onSave: (apiKey: String, months: Int, delayMillis: Int) -> Unit,
    onRemove: () -> Unit,
    dismiss: () -> Unit,
) {
    var apiKey by remember { mutableStateOf("") }
    var delayMillis by remember { mutableIntStateOf(cancelMillis) }
    var monthsText by remember { mutableStateOf(months.toString()) }
    val chosenMonths = monthsText.toIntOrNull()?.takeIf { it in 1..GeminiKeyStore.MAX_MONTHS }

    AlertDialog(
        // keeps the whole dialog, buttons included, above the keyboard
        modifier = Modifier.imePadding(),
        properties = DialogProperties(decorFitsSystemWindows = false),
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.voice_entry)) },
        text = {
            // scrolls so that the buttons stay reachable above the keyboard
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.voice_entry_explanation))
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    modifier = Modifier.testTag("gemini_api_key"),
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.gemini_api_key)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrect = false
                    )
                )
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    modifier = Modifier.testTag("voice_active_months"),
                    value = monthsText,
                    onValueChange = { monthsText = it },
                    singleLine = true,
                    isError = chosenMonths == null,
                    label = { Text(stringResource(R.string.voice_active_months)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Text(
                    modifier = Modifier.padding(top = 16.dp),
                    text = stringResource(
                        R.string.voice_cancel_delay,
                        delayMillis / MillisPerSecond
                    )
                )
                Slider(
                    modifier = Modifier.testTag("voice_cancel_delay"),
                    value = delayMillis.toFloat(),
                    onValueChange = { delayMillis = it.roundToInt() },
                    valueRange = DelayRange,
                    // the positions between the two ends
                    steps = (GeminiKeyStore.MAX_CANCEL_MILLIS - GeminiKeyStore.MIN_CANCEL_MILLIS) /
                        GeminiKeyStore.CANCEL_STEP_MILLIS - 1
                )
                if (enabled) {
                    TextButton(onClick = onRemove) {
                        Text(stringResource(R.string.voice_remove_key))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { chosenMonths?.let { onSave(apiKey, it, delayMillis) } },
                enabled = chosenMonths != null && (enabled || apiKey.isNotBlank())
            ) {
                Text(stringResource(R.string.voice_save))
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
