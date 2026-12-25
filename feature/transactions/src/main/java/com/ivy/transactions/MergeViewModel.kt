package com.ivy.transactions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivy.data.MergeUseCase
import com.ivy.data.db.dao.write.MergeDao
import com.ivy.data.model.AccountId
import com.ivy.data.model.CategoryId
import com.ivy.data.repository.AccountRepository
import com.ivy.data.repository.CategoryRepository
import com.ivy.navigation.Navigation
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** The category or account being merged away. */
class MergeSource(val id: UUID, val name: String, val isAccount: Boolean)

class MergeTarget(val id: UUID, val name: String)

data class MergeCounts(val transactions: Int, val transfersRemoved: Int)

@HiltViewModel
class MergeViewModel @Inject constructor(
    private val mergeUseCase: MergeUseCase,
    private val mergeDao: MergeDao,
    private val categoryRepository: CategoryRepository,
    private val accountRepository: AccountRepository,
    private val nav: Navigation,
) : ViewModel() {
    var targets by mutableStateOf(emptyList<MergeTarget>())
        private set
    var counts by mutableStateOf<MergeCounts?>(null)
        private set
    private var merging: Job? = null

    fun loadTargets(source: MergeSource) {
        viewModelScope.launch {
            targets = if (source.isAccount) {
                val accounts = accountRepository.findAll()
                val currency = accounts.firstOrNull { it.id.value == source.id }?.asset
                accounts.filter { it.id.value != source.id && it.asset == currency }
                    .map { MergeTarget(it.id.value, it.name.value) }
            } else {
                categoryRepository.findAll()
                    .filter { it.id.value != source.id }
                    .map { MergeTarget(it.id.value, it.name.value) }
            }
        }
    }

    fun loadCounts(source: MergeSource, target: MergeTarget) {
        counts = null
        viewModelScope.launch {
            counts = if (source.isAccount) {
                MergeCounts(
                    transactions = mergeDao.countAccountTransactions(source.id),
                    transfersRemoved = mergeDao.countTransfersBetween(source.id, target.id)
                )
            } else {
                MergeCounts(mergeDao.countCategoryTransactions(source.id), transfersRemoved = 0)
            }
        }
    }

    fun merge(source: MergeSource, target: MergeTarget) {
        if (merging?.isActive == true) return

        merging = viewModelScope.launch {
            if (source.isAccount) {
                mergeUseCase.accounts(AccountId(source.id), AccountId(target.id))
            } else {
                mergeUseCase.categories(CategoryId(source.id), CategoryId(target.id))
            }
            nav.back()
        }
    }
}
