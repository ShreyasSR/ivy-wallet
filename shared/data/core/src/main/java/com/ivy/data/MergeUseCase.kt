package com.ivy.data

import com.ivy.base.folder.FolderKind
import com.ivy.base.folder.FolderStore
import com.ivy.base.legacy.SharedPrefs
import com.ivy.base.threading.DispatchersProvider
import com.ivy.data.db.dao.write.MergeDao
import com.ivy.data.model.AccountId
import com.ivy.data.model.CategoryId
import com.ivy.data.repository.AccountRepository
import com.ivy.data.repository.CategoryRepository
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Moves everything from [source] into [target] and deletes [source]. */
class MergeUseCase @Inject constructor(
    private val mergeDao: MergeDao,
    private val categoryRepository: CategoryRepository,
    private val accountRepository: AccountRepository,
    private val sharedPrefs: SharedPrefs,
    private val dispatchers: DispatchersProvider,
) {
    suspend fun categories(source: CategoryId, target: CategoryId): Unit =
        withContext(dispatchers.io) {
            mergeDao.mergeCategory(source.value, target.value)
            // already deleted, this drops it from the repository's cache
            categoryRepository.deleteById(source)
            removeFromFolder(FolderKind.Categories, source.value.toString())
        }

    suspend fun accounts(source: AccountId, target: AccountId): Unit =
        withContext(dispatchers.io) {
            val accounts = accountRepository.findAll()
            val from = accounts.first { it.id == source }
            val into = accounts.first { it.id == target }
            require(from.asset == into.asset) { "Accounts must have the same currency" }

            mergeDao.mergeAccount(source.value, target.value)
            accountRepository.deleteById(source)
            removeFromFolder(FolderKind.Accounts, source.value.toString())

            val lastSelected = sharedPrefs.getString(SharedPrefs.LAST_SELECTED_ACCOUNT_ID, null)
            if (lastSelected == source.value.toString()) {
                sharedPrefs.putString(SharedPrefs.LAST_SELECTED_ACCOUNT_ID, target.value.toString())
            }
        }

    private fun removeFromFolder(kind: FolderKind, itemId: String) {
        val store = FolderStore(sharedPrefs)
        store.save(kind, store.load(kind).moveItem(itemId, null))
    }
}
