package com.ivy.data.db.dao.write

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import java.util.UUID

/**
 * Re-points everything which refers to one category or account to another one.
 * Soft deleted rows are moved too, so nothing is left pointing to a missing item.
 * Each merge is a single database transaction.
 */
@Dao
abstract class MergeDao {
    @Query("SELECT COUNT(*) FROM transactions WHERE categoryId = :id")
    abstract suspend fun countCategoryTransactions(id: UUID): Int

    @Query("SELECT COUNT(*) FROM transactions WHERE accountId = :id OR toAccountId = :id")
    abstract suspend fun countAccountTransactions(id: UUID): Int

    @Query(
        "SELECT COUNT(*) FROM transactions WHERE type = 'TRANSFER' " +
            "AND ((accountId = :source AND toAccountId = :target) " +
            "OR (accountId = :target AND toAccountId = :source)) " +
            "AND (toAmount IS NULL OR toAmount = amount)"
    )
    abstract suspend fun countTransfersBetween(source: UUID, target: UUID): Int

    @Transaction
    open suspend fun mergeCategory(source: UUID, target: UUID) {
        require(source != target)
        moveTransactionCategory(source, target)
        movePlannedPaymentCategory(source, target)
        budgetsWithCategory("%$source%").forEach {
            setBudgetCategories(it.id, replaceId(it.ids, source, target))
        }
        deleteCategory(source)
    }

    @Transaction
    open suspend fun mergeAccount(source: UUID, target: UUID) {
        require(source != target)
        // a transfer between the two would become a transfer to itself which changes nothing
        deleteTransfersBetween(source, target)
        moveTransactionAccount(source, target)
        moveTransactionToAccount(source, target)
        movePlannedPaymentAccount(source, target)
        moveLoanAccount(source, target)
        moveLoanRecordAccount(source, target)
        budgetsWithAccount("%$source%").forEach {
            setBudgetAccounts(it.id, replaceId(it.ids, source, target))
        }
        deleteAccount(source)
    }

    private fun replaceId(ids: String, source: UUID, target: UUID): String = ids
        .split(",")
        .map { if (it == source.toString()) target.toString() else it }
        .distinct()
        .joinToString(",")

    @Query("UPDATE transactions SET categoryId = :target WHERE categoryId = :source")
    protected abstract suspend fun moveTransactionCategory(source: UUID, target: UUID)

    @Query("UPDATE planned_payment_rules SET categoryId = :target WHERE categoryId = :source")
    protected abstract suspend fun movePlannedPaymentCategory(source: UUID, target: UUID)

    @Query(
        "SELECT id, categoryIdsSerialized AS ids FROM budgets " +
            "WHERE categoryIdsSerialized LIKE :pattern"
    )
    protected abstract suspend fun budgetsWithCategory(pattern: String): List<BudgetIds>

    @Query("UPDATE budgets SET categoryIdsSerialized = :ids WHERE id = :budgetId")
    protected abstract suspend fun setBudgetCategories(budgetId: UUID, ids: String)

    @Query("DELETE FROM categories WHERE id = :id")
    protected abstract suspend fun deleteCategory(id: UUID)

    @Query(
        "DELETE FROM transactions WHERE type = 'TRANSFER' " +
            "AND ((accountId = :source AND toAccountId = :target) " +
            "OR (accountId = :target AND toAccountId = :source)) " +
            "AND (toAmount IS NULL OR toAmount = amount)"
    )
    protected abstract suspend fun deleteTransfersBetween(source: UUID, target: UUID)

    @Query("UPDATE transactions SET accountId = :target WHERE accountId = :source")
    protected abstract suspend fun moveTransactionAccount(source: UUID, target: UUID)

    @Query("UPDATE transactions SET toAccountId = :target WHERE toAccountId = :source")
    protected abstract suspend fun moveTransactionToAccount(source: UUID, target: UUID)

    @Query("UPDATE planned_payment_rules SET accountId = :target WHERE accountId = :source")
    protected abstract suspend fun movePlannedPaymentAccount(source: UUID, target: UUID)

    @Query("UPDATE loans SET accountId = :target WHERE accountId = :source")
    protected abstract suspend fun moveLoanAccount(source: UUID, target: UUID)

    @Query("UPDATE loan_records SET accountId = :target WHERE accountId = :source")
    protected abstract suspend fun moveLoanRecordAccount(source: UUID, target: UUID)

    @Query(
        "SELECT id, accountIdsSerialized AS ids FROM budgets " +
            "WHERE accountIdsSerialized LIKE :pattern"
    )
    protected abstract suspend fun budgetsWithAccount(pattern: String): List<BudgetIds>

    @Query("UPDATE budgets SET accountIdsSerialized = :ids WHERE id = :budgetId")
    protected abstract suspend fun setBudgetAccounts(budgetId: UUID, ids: String)

    @Query("DELETE FROM accounts WHERE id = :id")
    protected abstract suspend fun deleteAccount(id: UUID)
}

class BudgetIds(val id: UUID, val ids: String)
