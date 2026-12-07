package io.github.nodyssey.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.nodyssey.data.local.NodeSeekDatabase
import io.github.nodyssey.data.local.toEntity
import io.github.nodyssey.model.TitleHighlights
import io.github.nodyssey.model.TitleKeywordKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.file.Files

/** Guards against a highlight becoming a block/alert and against losing rules on process restart. */
@RunWith(RobolectricTestRunner::class)
class TitleHighlightStoreTest {
    @Test
    fun `deduplicated literal highlights survive database reopening separately from blocks and alerts`() = runTest {
        val directory = Files.createTempDirectory("title-highlights").toFile()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val path = File(directory, "rules.db").absolutePath
        val clock = MutableClock()
        fun open() = Room.databaseBuilder(context, NodeSeekDatabase::class.java, path).build()
        var database = open()
        try {
            val store = TitleKeywordStore(database.titleKeywordDao(), clock)
            store.add(TitleKeywordKind.BLOCK, "hidden")
            store.add(TitleKeywordKind.ALERT, "watched")
            assertFalse(store.addHighlight("  "))
            assertTrue(store.addHighlight("  VPS  "))
            // The DAO orders by addedAtMillis; a frozen clock leaves ties unspecified in SQLite.
            // Advance before the duplicate too, so this still verifies it does not move the rule.
            clock.advanceBy(1)
            assertTrue(store.addHighlight("vps"))
            assertTrue(store.addHighlight("İ😀"))
            clock.advanceBy(1)
            assertTrue(store.addHighlight("(a+)+$"))
            assertEquals(listOf("VPS", "İ😀", "(a+)+$"), store.highlightKeywords.first())
            database.close()
            database = open()
            val reloaded = TitleKeywordStore(database.titleKeywordDao(), clock)
            assertEquals(listOf("VPS", "İ😀", "(a+)+$"), reloaded.highlightKeywords.first())
            assertEquals(listOf("hidden"), reloaded.current(TitleKeywordKind.BLOCK))
            assertEquals(listOf("watched"), reloaded.current(TitleKeywordKind.ALERT))
            assertEquals(listOf(TitleBlockRule("hidden", false)), reloaded.blockRules.first())
            reloaded.removeHighlight("VPS")
            assertEquals(listOf("İ😀", "(a+)+$"), TitleKeywordStore(database.titleKeywordDao(), clock).highlightKeywords.first())
        } finally {
            database.close()
            directory.deleteRecursively()
        }
    }

    @Test
    fun `highlighted cached titles remain in local feed search and rule count is bounded`() = runTest {
        val database = inMemoryDatabase()
        try {
            val store = TitleKeywordStore(database.titleKeywordDao(), MutableClock())
            val post = FakePostRemoteDataSource.summary(null, 1).copy(postId = 42, title = "VPS offer")
            database.feedDao().upsertPosts(listOf(post.toEntity(1)))
            store.addHighlight("vps")
            val repository = OfflineFirstPostRepository(database, FakePostRemoteDataSource(), MutableClock())
            assertEquals(listOf(42L), repository.search("VPS").first().map { it.summary.postId })
            repeat(TitleHighlights.MAX_RULES - 1) { store.addHighlight("word-$it") }
            assertFalse(store.addHighlight("too many"))
            assertEquals(TitleHighlights.MAX_RULES, store.highlightKeywords.first().size)
            assertEquals(emptyList<String>(), store.current(TitleKeywordKind.ALERT))
        } finally {
            database.close()
        }
    }
}
