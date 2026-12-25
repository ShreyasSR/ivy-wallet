package com.ivy.wallet.ui.folder

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.ivy.base.folder.Folder
import com.ivy.base.folder.FolderKind
import com.ivy.base.folder.FolderStore
import com.ivy.base.folder.FolderTree
import com.ivy.base.legacy.SharedPrefs
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.legacy.IvyWalletCtx
import com.ivy.legacy.data.model.TimePeriod
import com.ivy.legacy.ivyWalletCtx
import com.ivy.ui.R
import com.ivy.wallet.ui.theme.modal.ChoosePeriodModalData
import java.util.UUID

private class Moving(val id: String, val name: String, val isFolder: Boolean)

private class Organizing(val folderId: String?, val choosing: Boolean)

/** Folder state of a page which lists categories or accounts. */
class FolderPageState(
    private val sharedPrefs: SharedPrefs,
    private val ivyContext: IvyWalletCtx,
    private val kind: FolderKind,
) {
    private val store = FolderStore(sharedPrefs)

    var tree by mutableStateOf(store.load(kind))
        private set
    private var openId by mutableStateOf(OpenFolders[kind])
    private var moving by mutableStateOf<Moving?>(null)
    private var organizing by mutableStateOf<Organizing?>(null)
    private var creating by mutableStateOf(false)

    val folderId: String? get() = tree.folder(openId)?.id

    private var appPeriod by mutableStateOf(ivyContext.selectedPeriod)
    private var currentMonthOnly by mutableStateOf(
        sharedPrefs.getBoolean(SharedPrefs.CATEGORIES_SHOW_CURRENT_MONTH, false)
    )

    /** The period selected in the app, shared with the Home screen. */
    var selectedPeriod: TimePeriod
        get() = appPeriod
        set(value) {
            appPeriod = value
            ivyContext.updateSelectedPeriodInMemory(value)
        }

    var showCurrentMonth: Boolean
        get() = kind == FolderKind.Categories && currentMonthOnly
        set(value) {
            currentMonthOnly = value
            sharedPrefs.putBoolean(SharedPrefs.CATEGORIES_SHOW_CURRENT_MONTH, value)
        }

    /**
     * The period of the figures on the page, `null` for the current month.
     * Accounts follow the selected period only inside a folder.
     */
    val period: TimePeriod?
        get() = selectedPeriod.takeIf {
            !showCurrentMonth && (kind == FolderKind.Categories || folderId != null)
        }

    var choosingPeriod by mutableStateOf<ChoosePeriodModalData?>(null)

    fun open(id: String?) {
        openId = id
        OpenFolders[kind] = id
    }

    fun visibleFolders(search: String): List<Folder> =
        if (search.isEmpty()) tree.children(folderId) else emptyList()

    /** Without a search only the open folder is shown, a search looks everywhere. */
    fun isVisible(itemId: String, name: String, search: String): Boolean = if (search.isEmpty()) {
        tree.folderOf(itemId) == folderId
    } else {
        name.contains(search, ignoreCase = true)
    }

    fun isInside(itemId: String, folder: Folder): Boolean =
        tree.isWithin(tree.folderOf(itemId), folder.id)

    fun organize() {
        organizing = Organizing(folderId, choosing = false)
    }

    fun newFolder() {
        creating = true
    }

    fun moveItem(id: String, name: String) {
        moving = Moving(id, name, isFolder = false)
    }

    fun moveFolder(folder: Folder) {
        moving = Moving(folder.id, folder.name, isFolder = true)
    }

    private fun update(newTree: FolderTree) {
        tree = newTree
        store.save(kind, newTree)
    }

    @Suppress("UnstableCollections")
    @Composable
    fun Dialogs(items: List<FolderItem>) {
        organizing?.let { request ->
            OrganizeFoldersDialog(
                tree = tree,
                items = items,
                startFolderId = request.folderId,
                startChoosing = request.choosing,
                onChange = ::update,
                dismiss = { organizing = null }
            )
        }

        if (creating) {
            NameDialog(
                title = stringResource(R.string.new_folder),
                initialName = "",
                onConfirm = { name ->
                    val id = UUID.randomUUID().toString()
                    update(tree.create(id, name, folderId))
                    creating = false
                    // go straight to ticking what belongs in the new folder
                    organizing = Organizing(id, choosing = true)
                },
                dismiss = { creating = false }
            )
        }

        moving?.let { target ->
            MoveDialog(
                tree = tree,
                moving = target,
                onMove = { newTree ->
                    update(newTree)
                    moving = null
                },
                dismiss = { moving = null }
            )
        }
    }
}

@Composable
fun rememberFolderPageState(kind: FolderKind): FolderPageState {
    val context = LocalContext.current
    val ivyContext = ivyWalletCtx()
    return remember(kind) { FolderPageState(SharedPrefs(context), ivyContext, kind) }
}

@Composable
private fun MoveDialog(
    tree: FolderTree,
    moving: Moving,
    onMove: (FolderTree) -> Unit,
    dismiss: () -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    val currentId = if (moving.isFolder) {
        tree.folder(moving.id)?.parentId
    } else {
        tree.folderOf(moving.id)
    }
    fun FolderTree.move(targetId: String?) = if (moving.isFolder) {
        moveFolder(moving.id, targetId)
    } else {
        moveItem(moving.id, targetId)
    }

    Dialog(onDismissRequest = dismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(UI.shapes.r4)
                .background(UI.colors.pure)
                .padding(vertical = 16.dp)
        ) {
            Text(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                text = stringResource(R.string.move_to_folder, moving.name),
                style = UI.typo.b1.style(
                    color = UI.colors.pureInverse,
                    fontWeight = FontWeight.ExtraBold
                )
            )
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                item {
                    Destination(
                        name = stringResource(R.string.outside_folders),
                        level = 0,
                        current = currentId == null
                    ) {
                        onMove(tree.move(null))
                    }
                }
                val folders = tree.allInOrder().filter {
                    !moving.isFolder || tree.canMoveFolder(moving.id, it.id)
                }
                items(folders, key = { it.id }) {
                    Destination(
                        name = it.name,
                        level = tree.depth(it.id) - 1,
                        current = currentId == it.id
                    ) {
                        onMove(tree.move(it.id))
                    }
                }
            }
            TextButton(
                modifier = Modifier.padding(horizontal = 8.dp),
                onClick = { creating = true }
            ) {
                Text(stringResource(R.string.move_to_new_folder))
            }
            TextButton(
                modifier = Modifier.padding(horizontal = 8.dp),
                onClick = dismiss
            ) {
                Text(stringResource(R.string.cancel))
            }
        }
    }

    if (creating) {
        NameDialog(
            title = stringResource(R.string.new_folder),
            initialName = "",
            onConfirm = { name ->
                val id = UUID.randomUUID().toString()
                // next to where it is now, or at the top level if that's too deep
                val nearby = tree.create(id, name, currentId)
                val fits = nearby.folder(id) != null &&
                    (!moving.isFolder || nearby.canMoveFolder(moving.id, id))
                val withFolder = if (fits) nearby else tree.create(id, name, null)
                creating = false
                onMove(withFolder.move(id))
            },
            dismiss = { creating = false }
        )
    }
}

@Composable
private fun Destination(
    name: String,
    level: Int,
    current: Boolean,
    onClick: () -> Unit,
) {
    Text(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !current, onClick = onClick)
            .testTag("move_destination")
            .padding(start = (20 + level * 20).dp, end = 20.dp, top = 14.dp, bottom = 14.dp),
        text = if (current) "$name  ✓" else name,
        style = UI.typo.b2.style(
            color = if (current) UI.colors.gray else UI.colors.pureInverse,
            fontWeight = FontWeight.SemiBold
        )
    )
}

/** Creates a folder in the open one. */
@Composable
fun AddFolderButton(
    state: FolderPageState,
    modifier: Modifier = Modifier,
) {
    if (state.tree.canCreateIn(state.folderId)) {
        TextButton(
            modifier = modifier.padding(horizontal = 16.dp),
            onClick = state::newFolder
        ) {
            Text(
                text = stringResource(R.string.add_folder),
                style = UI.typo.b2.style(
                    color = UI.colors.pureInverse,
                    fontWeight = FontWeight.ExtraBold
                )
            )
        }
    }
}
