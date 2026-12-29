package com.ivy.data.drive

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

class DriveRetentionTest {
    private val start = Instant.parse("2026-12-29T12:00:00Z")

    private fun backup(daysAgo: Long, transactions: Int = 100, hoursAgo: Long = 0) = DriveBackup(
        id = "$daysAgo-$hoursAgo",
        name = "",
        created = start.minus(daysAgo, ChronoUnit.DAYS).minus(hoursAgo, ChronoUnit.HOURS),
        transactions = transactions
    )

    private fun deleted(backups: List<DriveBackup>): List<String> =
        DriveRetention.toDelete(backups, ZoneOffset.UTC).map { it.id }

    @Test
    fun `keeps only the newest backup of a day`() {
        val backups = listOf(backup(0), backup(0, hoursAgo = 1), backup(1))

        deleted(backups) shouldBe listOf("0-1")
    }

    @Test
    fun `keeps thirty days and one of each of twelve months`() {
        val backups = (0L until 800L).map { backup(it) }

        val kept = backups.size - deleted(backups).size

        // 30 days reaching back to 30 November, which is also November's newest,
        // then the newest of the 10 months before
        kept shouldBe 30 + 10
    }

    @Test
    fun `removes nothing when the newest backup is far smaller`() {
        val backups = listOf(
            backup(0, transactions = 10),
            backup(0, transactions = 10, hoursAgo = 1),
            backup(1, transactions = 100)
        )

        deleted(backups).shouldBeEmpty()
    }

    @Test
    fun `nothing to delete without backups`() {
        deleted(emptyList()).shouldBeEmpty()
    }
}
