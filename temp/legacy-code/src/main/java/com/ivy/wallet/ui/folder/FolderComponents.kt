package com.ivy.wallet.ui.folder

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ivy.base.folder.FolderKind
import com.ivy.base.folder.FolderTree
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.ui.R
import com.ivy.wallet.ui.theme.components.IvyIcon
import com.ivy.wallet.ui.theme.modal.AddModalBackHandling
import java.util.UUID

/** Keeps the open folder of a page while the user navigates away and back. */
object OpenFolders {
    private val folderIds = mutableMapOf<FolderKind, String?>()

    operator fun get(kind: FolderKind): String? = folderIds[kind]

    operator fun set(kind: FolderKind, folderId: String?) {
        folderIds[kind] = folderId
    }
}

/** A full width folder for the list pages. */
@Composable
fun FolderCard(
    name: String,
    itemCount: Int,
    summary: String?,
    modifier: Modifier = Modifier,
    onMove: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(UI.shapes.r4)
            .border(2.dp, UI.colors.medium, UI.shapes.r4)
            .clickable(onClick = onClick)
            .testTag("folder_card")
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IvyIcon(icon = R.drawable.ic_vue_files_folder, tint = UI.colors.pureInverse)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "$name ($itemCount)",
                style = UI.typo.b1.style(
                    color = UI.colors.pureInverse,
                    fontWeight = FontWeight.ExtraBold
                )
            )
            if (summary != null) {
                Text(
                    text = summary,
                    style = UI.typo.nB2.style(color = UI.colors.gray)
                )
            }
        }
        if (onMove != null) {
            MoveButton(tint = UI.colors.pureInverse, onClick = onMove)
        }
        IvyIcon(icon = R.drawable.ic_arrow_right, tint = UI.colors.pureInverse)
    }
}

/** A compact folder for the pickers. */
@Composable
fun FolderChip(
    name: String,
    itemCount: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .clip(UI.shapes.rFull)
            .border(2.dp, UI.colors.pureInverse, UI.shapes.rFull)
            .clickable(onClick = onClick)
            .testTag("folder_chip")
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IvyIcon(icon = R.drawable.ic_vue_files_folder, tint = UI.colors.pureInverse)
        Spacer(Modifier.width(8.dp))
        Text(
            text = "$name ($itemCount)",
            style = UI.typo.b2.style(
                color = UI.colors.pureInverse,
                fontWeight = FontWeight.ExtraBold
            )
        )
    }
}

@Composable
fun MoveButton(
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    IvyIcon(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag("move_to_folder")
            .padding(8.dp),
        icon = R.drawable.ic_move_to_folder,
        tint = tint,
        contentDescription = stringResource(R.string.organize_folders)
    )
}

/** Tells that an item shown outside its folder lives in one. */
@Composable
fun FolderPathLabel(
    path: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.testTag("folder_path"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IvyIcon(
            modifier = Modifier.size(16.dp),
            icon = R.drawable.ic_vue_files_folder,
            tint = tint
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = path,
            style = UI.typo.c.style(color = tint, fontWeight = FontWeight.Bold)
        )
    }
}

/** Shows where the user is; tapping it (or system back) goes one level up. */
@Composable
fun FolderBreadcrumb(
    tree: FolderTree,
    folderId: String?,
    modifier: Modifier = Modifier,
    onOpen: (String?) -> Unit,
) {
    val folder = tree.folder(folderId)

    val backHandlerId = remember { UUID.randomUUID() }
    AddModalBackHandling(
        modalId = backHandlerId,
        visible = folder != null,
        action = { onOpen(tree.folder(folderId)?.parentId) }
    )

    if (folder == null) return

    val topLevel = stringResource(R.string.folders_top_level)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onOpen(folder.parentId) }
            .testTag("folder_breadcrumb")
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IvyIcon(icon = R.drawable.ic_back, tint = UI.colors.pureInverse)
        Spacer(Modifier.width(8.dp))
        Text(
            text = (listOf(topLevel) + tree.path(folderId).map { it.name }).joinToString(" / "),
            style = UI.typo.b2.style(
                color = UI.colors.pureInverse,
                fontWeight = FontWeight.Bold
            )
        )
    }
}
