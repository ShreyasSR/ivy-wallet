package com.ivy.transactions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.legacy.ui.SearchInput
import com.ivy.legacy.utils.selectEndTextFieldValue
import com.ivy.navigation.screenScopedViewModel
import com.ivy.ui.R

@Composable
fun MergeButton(
    source: MergeSource,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    val viewModel: MergeViewModel = screenScopedViewModel()
    var picking by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<MergeTarget?>(null) }

    Text(
        modifier = modifier
            .clip(UI.shapes.rFull)
            .border(2.dp, contentColor, UI.shapes.rFull)
            .clickable {
                viewModel.loadTargets(source)
                picking = true
            }
            .testTag("merge_into")
            .padding(horizontal = 20.dp, vertical = 8.dp),
        text = stringResource(R.string.merge_into),
        style = UI.typo.b2.style(color = contentColor, fontWeight = FontWeight.ExtraBold)
    )

    if (picking) {
        TargetPicker(
            sourceName = source.name,
            targets = viewModel.targets,
            onPick = {
                viewModel.loadCounts(source, it)
                target = it
                picking = false
            },
            dismiss = { picking = false }
        )
    }

    target?.let { into ->
        ConfirmMerge(
            source = source,
            target = into,
            counts = viewModel.counts,
            onConfirm = {
                viewModel.merge(source, into)
                target = null
            },
            dismiss = { target = null }
        )
    }
}

@Suppress("UnstableCollections")
@Composable
private fun TargetPicker(
    sourceName: String,
    targets: List<MergeTarget>,
    onPick: (MergeTarget) -> Unit,
    dismiss: () -> Unit,
) {
    var query by remember { mutableStateOf(selectEndTextFieldValue("")) }

    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(UI.colors.pure)
                .systemBarsPadding()
                .imePadding()
                .padding(vertical = 16.dp)
        ) {
            Text(
                modifier = Modifier.padding(horizontal = 16.dp),
                text = stringResource(R.string.merge_title, sourceName),
                style = UI.typo.b1.style(
                    color = UI.colors.pureInverse,
                    fontWeight = FontWeight.ExtraBold
                )
            )
            TextButton(onClick = dismiss) {
                Text(stringResource(R.string.cancel))
            }
            SearchInput(
                searchQueryTextFieldValue = query,
                hint = stringResource(R.string.search),
                focus = false,
                showClearIcon = query.text.isNotEmpty(),
                onSetSearchQueryTextField = { query = it }
            )
            val matches = targets.filter {
                it.name.contains(query.text.trim(), ignoreCase = true)
            }
            LazyColumn(Modifier.weight(1f)) {
                items(matches, key = { it.id }) {
                    Text(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(it) }
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        text = it.name,
                        style = UI.typo.b1.style(color = UI.colors.pureInverse)
                    )
                }
            }
        }
    }
}

@Composable
private fun ConfirmMerge(
    source: MergeSource,
    target: MergeTarget,
    counts: MergeCounts?,
    onConfirm: () -> Unit,
    dismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.merge_confirm_title, source.name, target.name)) },
        text = {
            if (counts != null) {
                Column {
                    Text(
                        stringResource(
                            R.string.merge_confirm,
                            counts.transactions,
                            target.name,
                            source.name
                        )
                    )
                    if (counts.transfersRemoved > 0) {
                        Text(
                            modifier = Modifier.padding(top = 12.dp),
                            text = stringResource(R.string.merge_transfers, counts.transfersRemoved)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = counts != null) {
                Text(stringResource(R.string.merge))
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
