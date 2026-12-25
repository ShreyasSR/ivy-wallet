package com.ivy.wallet.ui.edit.core

import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ivy.base.folder.Folder
import com.ivy.base.folder.FolderKind
import com.ivy.base.folder.FolderStore
import com.ivy.base.legacy.SharedPrefs
import com.ivy.base.model.TransactionType
import com.ivy.legacy.datamodel.Account
import com.ivy.legacy.ui.SearchInput
import com.ivy.legacy.utils.hideKeyboard
import com.ivy.legacy.utils.selectEndTextFieldValue
import com.ivy.ui.R
import com.ivy.wallet.ui.folder.FolderBreadcrumb
import com.ivy.wallet.ui.folder.FolderChip
import com.ivy.wallet.ui.theme.components.WrapContentRow
import com.ivy.wallet.ui.theme.modal.IvyModal
import com.ivy.wallet.ui.theme.modal.ModalTitle
import java.util.UUID

internal enum class AccountPicker { From, To }

internal class AccountPickerState(
    private val chooseOnStart: Boolean,
    private val onChooseStartAccounts: () -> Unit,
) {
    var picking by mutableStateOf(AccountPicker.From.takeIf { chooseOnStart })
    private var choosingOnStart = chooseOnStart

    fun onSelected(type: TransactionType) {
        val chooseDestinationNext = choosingOnStart &&
            type == TransactionType.TRANSFER &&
            picking == AccountPicker.From
        if (chooseDestinationNext) {
            picking = AccountPicker.To
        } else {
            close()
        }
    }

    fun close() {
        picking = null
        if (choosingOnStart) {
            choosingOnStart = false
            onChooseStartAccounts()
        }
    }
}

@Composable
internal fun rememberAccountPickerState(
    chooseOnStart: Boolean,
    onChooseStartAccounts: () -> Unit
): AccountPickerState {
    val latestOnChoose by rememberUpdatedState(onChooseStartAccounts)
    return remember { AccountPickerState(chooseOnStart) { latestOnChoose() } }
}

@Deprecated("Old design system. Use `:ivy-design` and Material3")
@Suppress("UnstableCollections")
@Composable
internal fun BoxWithConstraintsScope.AccountPickerModal(
    state: AccountPickerState,
    type: TransactionType,
    accounts: List<Account>,
    selectedAccount: Account?,
    toAccount: Account?,
    onSelectedAccountChange: (Account) -> Unit,
    onToAccountChange: (Account) -> Unit,
) {
    val view = LocalView.current
    val id = remember { UUID.randomUUID() }
    val choosingDestination = state.picking == AccountPicker.To

    ChooseAccountModal(
        id = id,
        visible = state.picking != null,
        title = stringResource(
            when {
                type != TransactionType.TRANSFER -> R.string.choose_account
                choosingDestination -> R.string.choose_destination_account
                else -> R.string.choose_source_account
            }
        ),
        accounts = accounts,
        selectedAccount = if (choosingDestination) toAccount else selectedAccount,
        onSelect = {
            if (choosingDestination) onToAccountChange(it) else onSelectedAccountChange(it)
            state.onSelected(type)
            if (state.picking == null) hideKeyboard(view)
        },
        dismiss = {
            hideKeyboard(view)
            state.close()
        }
    )
}

@Deprecated("Old design system. Use `:ivy-design` and Material3")
@Suppress("UnstableCollections")
@Composable
private fun BoxWithConstraintsScope.ChooseAccountModal(
    id: UUID,
    visible: Boolean,
    title: String,
    accounts: List<Account>,
    selectedAccount: Account?,
    onSelect: (Account) -> Unit,
    dismiss: () -> Unit
) {
    IvyModal(
        id = id,
        visible = visible,
        dismiss = dismiss,
        PrimaryAction = {}
    ) {
        Spacer(Modifier.height(32.dp))

        ModalTitle(text = title)

        Spacer(Modifier.height(24.dp))

        val context = LocalContext.current
        val autoFocusSearch = remember {
            SharedPrefs(context).getBoolean(SharedPrefs.AUTO_FOCUS_ACCOUNT_SEARCH, true)
        }
        var searchQuery by remember(title) { mutableStateOf(selectEndTextFieldValue("")) }
        SearchInput(
            searchQueryTextFieldValue = searchQuery,
            hint = stringResource(R.string.search_accounts),
            focus = autoFocusSearch,
            showClearIcon = searchQuery.text.isNotEmpty(),
            onSetSearchQueryTextField = { searchQuery = it }
        )

        Spacer(Modifier.height(16.dp))

        val folders = remember { FolderStore(SharedPrefs(context)).load(FolderKind.Accounts) }
        var folderId by remember(title) { mutableStateOf<String?>(null) }
        val search = searchQuery.text.trim()
        if (search.isEmpty()) {
            FolderBreadcrumb(tree = folders, folderId = folderId) { folderId = it }
        }

        // search looks through all folders
        val visibleAccounts = accounts.filter {
            if (search.isEmpty()) {
                folders.folderOf(it.id.toString()) == folderId
            } else {
                it.name.contains(search, ignoreCase = true)
            }
        }
        val visibleFolders = if (search.isEmpty()) folders.children(folderId) else emptyList()

        WrapContentRow(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalMarginBetweenItems = 12.dp,
            verticalMarginBetweenRows = 12.dp,
            items = visibleFolders + visibleAccounts
        ) { item ->
            when (item) {
                is Folder -> FolderChip(
                    name = item.name,
                    itemCount = folders.countItems(item.id, accounts.map { it.id.toString() })
                ) {
                    folderId = item.id
                }

                is Account -> Account(
                    account = item,
                    selected = item == selectedAccount,
                    testTag = "choose_account_button",
                    onClick = { onSelect(item) },
                    folderPath = if (search.isEmpty()) {
                        null
                    } else {
                        folders.pathName(item.id.toString())
                    }
                )
            }
        }

        Spacer(Modifier.height(56.dp))
    }
}
