package com.ivy.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ivy.base.number.DecimalsMode
import com.ivy.base.number.DigitGrouping
import com.ivy.base.number.NumberFormat
import com.ivy.base.number.NumberFormatting
import com.ivy.base.number.NumberSeparators
import com.ivy.base.number.ShortStyle
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.ui.R

private const val SampleAmount = 12345678.0
private const val SampleDecimals = 1234.5
private const val SampleShort = 250000.0

private fun preview(format: NumberFormat): String = listOf(
    NumberFormatting.amount(SampleAmount, format),
    NumberFormatting.amount(SampleDecimals, format),
    NumberFormatting.short(SampleShort, format)
).joinToString("   ")

@Composable
fun NumberFormatSetting(
    format: NumberFormat,
    onChange: (NumberFormat) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dialogVisible by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(UI.shapes.r4)
            .background(UI.colors.medium)
            .clickable { dialogVisible = true }
            .testTag("number_format")
            .padding(horizontal = 24.dp, vertical = 20.dp)
    ) {
        Text(
            text = stringResource(R.string.number_format),
            style = UI.typo.b2.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Bold)
        )
        Text(
            text = preview(format),
            style = UI.typo.nB2.style(color = UI.colors.gray)
        )
    }

    if (dialogVisible) {
        NumberFormatDialog(
            format = format,
            onChange = onChange,
            dismiss = { dialogVisible = false }
        )
    }
}

@Composable
private fun NumberFormatDialog(
    format: NumberFormat,
    onChange: (NumberFormat) -> Unit,
    dismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(UI.colors.pure)
                .systemBarsPadding()
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    modifier = Modifier.weight(1f),
                    text = stringResource(R.string.number_format),
                    style = UI.typo.b1.style(
                        color = UI.colors.pureInverse,
                        fontWeight = FontWeight.ExtraBold
                    )
                )
                TextButton(onClick = dismiss) {
                    Text(stringResource(R.string.done))
                }
            }
            Text(
                modifier = Modifier.padding(vertical = 12.dp),
                text = preview(format),
                style = UI.typo.nB1.style(
                    color = UI.colors.pureInverse,
                    fontWeight = FontWeight.Bold
                )
            )
            Column(Modifier.verticalScroll(rememberScrollState())) {
                GroupingAndSeparators(format = format, onChange = onChange)
                DecimalsAndShort(format = format, onChange = onChange)
            }
        }
    }
}

@Composable
private fun GroupingAndSeparators(
    format: NumberFormat,
    onChange: (NumberFormat) -> Unit,
) {
    Column {
        Section(stringResource(R.string.digit_grouping))
        DigitGrouping.entries.forEach {
            val name = when (it) {
                DigitGrouping.Thousands -> R.string.grouping_thousands
                DigitGrouping.Indian -> R.string.grouping_indian
                DigitGrouping.None -> R.string.grouping_none
            }
            Choice(stringResource(name), it == format.grouping) {
                onChange(format.copy(grouping = it))
            }
        }

        Section(stringResource(R.string.number_separators))
        NumberSeparators.entries.forEach {
            val name = when (it) {
                NumberSeparators.Device -> stringResource(R.string.device_default)
                NumberSeparators.CommaDot -> "1,234.56"
                NumberSeparators.DotComma -> "1.234,56"
                NumberSeparators.SpaceDot -> "1 234.56"
            }
            Choice(name, it == format.separators) {
                onChange(format.copy(separators = it))
            }
        }
    }
}

@Composable
private fun DecimalsAndShort(
    format: NumberFormat,
    onChange: (NumberFormat) -> Unit,
) {
    Column {
        Section(stringResource(R.string.number_decimals))
        DecimalsMode.entries.forEach {
            val name = when (it) {
                DecimalsMode.Always -> R.string.decimals_always
                DecimalsMode.HideZero -> R.string.decimals_hide_zero
                DecimalsMode.Never -> R.string.decimals_never
            }
            Choice(stringResource(name), it == format.decimals) {
                onChange(format.copy(decimals = it))
            }
        }

        Section(stringResource(R.string.short_amounts))
        ShortStyle.entries.forEach {
            val name = when (it) {
                ShortStyle.Thousands -> "k / m"
                ShortStyle.Indian -> "k / L / Cr"
                ShortStyle.Off -> stringResource(R.string.short_off)
            }
            Choice(name, it == format.shortStyle) {
                onChange(format.copy(shortStyle = it))
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
        text = title,
        style = UI.typo.c.style(color = UI.colors.gray, fontWeight = FontWeight.ExtraBold)
    )
}

@Composable
private fun Choice(
    name: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Text(text = name, style = UI.typo.b2.style(color = UI.colors.pureInverse))
    }
}
