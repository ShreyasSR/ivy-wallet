package com.ivy.wallet.ui.folder

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.legacy.ivyWalletCtx
import com.ivy.legacy.utils.dateNowUTC
import com.ivy.ui.R
import com.ivy.wallet.ui.theme.modal.ChoosePeriodModal
import com.ivy.wallet.ui.theme.modal.ChoosePeriodModalData
import com.ivy.wallet.ui.theme.wallet.PeriodSelector

/** The picker of the period selected in the app. */
@Composable
fun FolderPeriodPicker(
    state: FolderPageState,
    modifier: Modifier = Modifier,
) {
    val ivyContext = ivyWalletCtx()
    val period = state.selectedPeriod
    val shiftMonth: (Long) -> Unit = { months ->
        period.month?.let {
            state.selectedPeriod =
                it.incrementMonthPeriod(ivyContext, months, period.year ?: dateNowUTC().year)
        }
    }

    PeriodSelector(
        modifier = modifier,
        period = period,
        onPreviousMonth = { shiftMonth(-1L) },
        onNextMonth = { shiftMonth(1L) },
        onShowChoosePeriodModal = { state.choosingPeriod = ChoosePeriodModalData(period = period) }
    )
}

@Composable
fun ShowCurrentMonthSwitch(
    state: FolderPageState,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { state.showCurrentMonth = !state.showCurrentMonth }
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            modifier = Modifier.weight(1f),
            text = stringResource(R.string.show_current_month),
            style = UI.typo.b2.style(
                color = UI.colors.pureInverse,
                fontWeight = FontWeight.Bold
            )
        )
        Switch(
            checked = state.showCurrentMonth,
            onCheckedChange = { state.showCurrentMonth = it }
        )
    }
}

/** Income and expenses of the open folder. */
@Composable
fun FolderTotals(
    income: String,
    expenses: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        Total(label = stringResource(R.string.income), value = income)
        Total(label = stringResource(R.string.expenses), value = expenses)
    }
}

@Composable
private fun Total(
    label: String,
    value: String,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = UI.typo.c.style(color = UI.colors.gray, fontWeight = FontWeight.ExtraBold)
        )
        Text(
            text = value,
            style = UI.typo.nB1.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Bold)
        )
    }
}

/** Must be placed above the page content. */
@Composable
fun BoxWithConstraintsScope.FolderPeriodModal(state: FolderPageState) {
    var shown by remember { mutableStateOf<ChoosePeriodModalData?>(null) }
    shown = state.choosingPeriod

    ChoosePeriodModal(
        modal = shown,
        dismiss = { state.choosingPeriod = null }
    ) {
        state.selectedPeriod = it
    }
}
