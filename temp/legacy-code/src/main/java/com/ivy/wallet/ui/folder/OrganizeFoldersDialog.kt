package com.ivy.wallet.ui.folder

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ivy.base.folder.FolderTree
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.legacy.ui.SearchInput
import com.ivy.legacy.utils.selectEndTextFieldValue
import com.ivy.ui.R
import java.util.UUID

class FolderItem(val id: String, val name: String)

private enum class NameAction { Create, Rename }

@Suppress("UnstableCollections")
@Composable
fun OrganizeFoldersDialog(
    tree: FolderTree,
    items: List<FolderItem>,
    startFolderId: String?,
    startChoosing: Boolean,
    onChange: (FolderTree) -> Unit,
    dismiss: () -> Unit,
) {
    var folderId by remember { mutableStateOf(startFolderId) }
    var choosing by remember { mutableStateOf(startChoosing) }

    Dialog(
        onDismissRequest = {
            when {
                choosing -> choosing = false
                folderId != null -> folderId = tree.folder(folderId)?.parentId
                else -> dismiss()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(UI.colors.pure)
                .imePadding()
                .padding(16.dp)
        ) {
            val current = tree.folder(folderId)
            if (choosing && current != null) {
                ChooseContents(
                    tree = tree,
                    folderId = current.id,
                    items = items,
                    onCancel = { choosing = false },
                    onApply = {
                        onChange(it)
                        choosing = false
                    }
                )
            } else {
                Browse(
                    tree = tree,
                    folderId = current?.id,
                    items = items,
                    onOpen = { folderId = it },
                    onChange = onChange,
                    onChooseContents = { choosing = true },
                    dismiss = dismiss
                )
            }
        }
    }
}

@Suppress("UnstableCollections", "LongMethod")
@Composable
private fun ColumnScope.Browse(
    tree: FolderTree,
    folderId: String?,
    items: List<FolderItem>,
    onOpen: (String?) -> Unit,
    onChange: (FolderTree) -> Unit,
    onChooseContents: () -> Unit,
    dismiss: () -> Unit,
) {
    var nameAction by remember { mutableStateOf<NameAction?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    Header(
        title = stringResource(R.string.organize_folders),
        action = stringResource(R.string.done),
        onAction = dismiss
    )

    val topLevel = stringResource(R.string.folders_top_level)
    Text(
        modifier = Modifier.padding(vertical = 8.dp),
        text = (listOf(topLevel) + tree.path(folderId).map { it.name }).joinToString(" / "),
        style = UI.typo.b2.style(color = UI.colors.gray, fontWeight = FontWeight.Bold)
    )

    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (folderId != null) {
            TextButton(onClick = { onOpen(tree.folder(folderId)?.parentId) }) {
                Text(stringResource(R.string.back))
            }
        }
        if (tree.canCreateIn(folderId)) {
            TextButton(onClick = { nameAction = NameAction.Create }) {
                Text(stringResource(R.string.new_folder))
            }
        }
    }
    if (folderId != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onChooseContents) {
                Text(stringResource(R.string.add_to_folder))
            }
            TextButton(onClick = { nameAction = NameAction.Rename }) {
                Text(stringResource(R.string.rename))
            }
            TextButton(onClick = { confirmDelete = true }) {
                Text(stringResource(R.string.delete))
            }
        }
    }

    LazyColumn(Modifier.weight(1f)) {
        if (folderId == null) {
            item { Hint(stringResource(R.string.folder_top_level_hint)) }
        }
        items(tree.children(folderId), key = { "folder_${it.id}" }) { folder ->
            val count = tree.countItems(folder.id, items.map { it.id })
            FolderCard(
                modifier = Modifier.padding(vertical = 4.dp),
                name = folder.name,
                itemCount = count,
                summary = null
            ) {
                onOpen(folder.id)
            }
        }
        if (folderId != null) {
            items(items.filter { tree.folderOf(it.id) == folderId }, key = { it.id }) {
                Text(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    text = it.name,
                    style = UI.typo.b1.style(color = UI.colors.pureInverse)
                )
            }
        }
    }

    nameAction?.let { action ->
        NameDialog(
            title = stringResource(
                if (action == NameAction.Create) R.string.new_folder else R.string.rename_folder
            ),
            initialName = if (action == NameAction.Rename) {
                tree.folder(folderId)?.name.orEmpty()
            } else {
                ""
            },
            onConfirm = { name ->
                if (action == NameAction.Create) {
                    onChange(tree.create(UUID.randomUUID().toString(), name, folderId))
                } else if (folderId != null) {
                    onChange(tree.rename(folderId, name))
                }
                nameAction = null
            },
            dismiss = { nameAction = null }
        )
    }

    if (confirmDelete && folderId != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_folder)) },
            text = { Text(stringResource(R.string.delete_folder_description)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        val parentId = tree.folder(folderId)?.parentId
                        onChange(tree.delete(folderId))
                        onOpen(parentId)
                    }
                ) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Suppress("UnstableCollections")
@Composable
private fun ColumnScope.ChooseContents(
    tree: FolderTree,
    folderId: String,
    items: List<FolderItem>,
    onCancel: () -> Unit,
    onApply: (FolderTree) -> Unit,
) {
    var itemIds by remember {
        mutableStateOf(items.map { it.id }.filter { tree.folderOf(it) == folderId }.toSet())
    }
    var folderIds by remember {
        mutableStateOf(tree.children(folderId).map { it.id }.toSet())
    }
    var query by remember { mutableStateOf(selectEndTextFieldValue("")) }

    Header(
        title = tree.folder(folderId)?.name.orEmpty(),
        action = stringResource(R.string.done),
        onAction = { onApply(tree.setContents(folderId, itemIds, folderIds)) }
    )
    TextButton(onClick = onCancel) {
        Text(stringResource(R.string.cancel))
    }
    SearchInput(
        searchQueryTextFieldValue = query,
        hint = stringResource(R.string.search),
        focus = false,
        showClearIcon = query.text.isNotEmpty(),
        onSetSearchQueryTextField = { query = it }
    )

    val search = query.text.trim()
    val folders = tree.folders.filter {
        it.name.contains(search, ignoreCase = true) && tree.canMoveFolder(it.id, folderId)
    }
    LazyColumn(Modifier.weight(1f)) {
        items(folders, key = { "folder_${it.id}" }) { folder ->
            CheckRow(
                name = "📁 ${folder.name}",
                location = tree.path(folder.parentId).joinToString(" / ") { it.name },
                checked = folder.id in folderIds
            ) {
                folderIds = folderIds.toggle(folder.id)
            }
        }
        items(items.filter { it.name.contains(search, ignoreCase = true) }, key = { it.id }) {
            CheckRow(
                name = it.name,
                location = tree.path(tree.folderOf(it.id)).joinToString(" / ") { f -> f.name },
                checked = it.id in itemIds
            ) {
                itemIds = itemIds.toggle(it.id)
            }
        }
    }
}

private fun Set<String>.toggle(id: String): Set<String> = if (id in this) this - id else this + id

@Composable
private fun Header(
    title: String,
    action: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            modifier = Modifier.weight(1f),
            text = title,
            style = UI.typo.b1.style(
                color = UI.colors.pureInverse,
                fontWeight = FontWeight.ExtraBold
            )
        )
        TextButton(onClick = onAction) {
            Text(action)
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        modifier = Modifier.padding(vertical = 8.dp),
        text = text,
        style = UI.typo.nB2.style(color = UI.colors.gray)
    )
}

@Composable
private fun CheckRow(
    name: String,
    location: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Column {
            Text(text = name, style = UI.typo.b2.style(color = UI.colors.pureInverse))
            if (location.isNotEmpty()) {
                Text(text = location, style = UI.typo.nC.style(color = UI.colors.gray))
            }
        }
    }
}

@Composable
internal fun NameDialog(
    title: String,
    initialName: String,
    onConfirm: (String) -> Unit,
    dismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    val focus = remember { FocusRequester() }

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = {
            LaunchedEffect(Unit) { focus.requestFocus() }
            OutlinedTextField(
                modifier = Modifier.focusRequester(focus),
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.folder_name)) }
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
