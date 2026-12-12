package me.rerere.rikkahub.data.db.migrations

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.requery.android.database.sqlite.RequerySQLiteOpenHelperFactory
import me.rerere.rikkahub.data.db.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Instrumented migration tests for the fork's version range right after the merge with
 * upstream 3.1.2.
 *
 * - v30 -> v31 ([Migration_30_31]) is the fork's consolidation step. Issue #105: a database
 *   restored from an upstream backup can already carry `workspaces.shell_compatibility_mode`
 *   (stamped v30 by `ImportedDatabaseReconciler` before it learned about the column). The old
 *   `AutoMigration(from = 30, to = 31)` unconditionally re-ADDed the column and crashed with
 *   "duplicate column name". A plain v30 database has to gain it, and a v30 database that
 *   already has it has to migrate without a duplicate column.
 * - v31 -> v32 ([Migration_31_32]) is upstream 3.1.2's usage ledger step, shifted by one
 *   because the fork spent 31 on the consolidation above. It has to backfill `usage_record`
 *   from the assistant messages already stored in `message_node`.
 */
@RunWith(AndroidJUnit4::class)
class Migration_30_31_Test {
    private val TEST_DB = "migration-30-31-test"

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
        emptyList(),
        RequerySQLiteOpenHelperFactory(),
    )

    @Test
    fun migrate30To31_plainDatabase_addsShellCompatibilityModeColumn() {
        helper.createDatabase(TEST_DB, 30).apply { close() }

        val db = helper.runMigrationsAndValidate(TEST_DB, 31, true, Migration_30_31)

        val cursor = db.query("SELECT * FROM workspaces LIMIT 0")
        val columns = cursor.columnNames.toList()
        cursor.close()

        assertTrue("workspaces should gain shell_compatibility_mode", columns.contains("shell_compatibility_mode"))
        db.close()
    }

    @Test
    fun migrate30To31_columnAlreadyPresent_migratesWithoutDuplicateColumnError() {
        helper.createDatabase(TEST_DB, 30).apply {
            // Simulates a database restored from an upstream 2.5.x backup that
            // ImportedDatabaseReconciler stamped straight to v30 before it already carried this
            // column (issue #105): the column exists even though the file is stamped at v30.
            execSQL("ALTER TABLE `workspaces` ADD COLUMN `shell_compatibility_mode` INTEGER NOT NULL DEFAULT 0")
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 31, true, Migration_30_31)

        val cursor = db.query("SELECT * FROM workspaces LIMIT 0")
        val occurrences = cursor.columnNames.count { it == "shell_compatibility_mode" }
        cursor.close()

        assertTrue("shell_compatibility_mode should appear exactly once, not duplicated", occurrences == 1)
        db.close()
    }

    @Test
    fun backfillsUsageOfAssistantMessagesInAllBranches() {
        helper.createDatabase(TEST_DB, 30).apply {
            execSQL(
                "INSERT INTO ConversationEntity (id, assistant_id, title, nodes, create_at, update_at) " +
                    "VALUES ('conv', 'assistant', 'Test', '[]', 1000, 1000)"
            )
            insertNode(
                "node-1",
                0,
                """[{"role":"user","createdAt":"2026-08-12T09:00:00"}]""",
            )
            // 一个节点两个分支，都要算进去；没有 usage 和 usage 全为 0 的跳过
            insertNode(
                "node-2",
                1,
                """[
                    {"role":"assistant","createdAt":"2026-08-12T09:01:00.123","modelId":"model-a",
                     "modelSnapshot":{"modelId":"gpt-a","displayName":"A"},
                     "usage":{"promptTokens":100,"completionTokens":40,"cachedTokens":20}},
                    {"role":"assistant","createdAt":"2026-08-12T09:02","modelId":"model-b",
                     "usage":{"promptTokens":50,"completionTokens":10,"cachedTokens":0}},
                    {"role":"assistant","createdAt":"2026-08-12T09:03:00"},
                    {"role":"assistant","createdAt":"2026-08-12T09:04:00",
                     "usage":{"promptTokens":0,"completionTokens":0,"cachedTokens":0}}
                ]""",
            )
            insertNode("node-3", 2, "not json")
            close()
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 32, true, Migration_30_31, Migration_31_32)

        val rows = db.query(
            "SELECT created_at, source, model_id, model_name, assistant_id, conversation_id, " +
                "prompt_tokens, completion_tokens, cached_tokens FROM usage_record ORDER BY created_at"
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        listOf(
                            cursor.getLong(0),
                            cursor.getString(1),
                            cursor.getString(2),
                            cursor.getString(3),
                            cursor.getString(4),
                            cursor.getString(5),
                            cursor.getInt(6),
                            cursor.getInt(7),
                            cursor.getInt(8),
                        )
                    )
                }
            }
        }
        db.close()

        assertEquals(
            listOf(
                listOf(epochMillis("2026-08-12T09:01:00"), "CHAT", "model-a", "gpt-a", "assistant", "conv", 100, 40, 20),
                listOf(epochMillis("2026-08-12T09:02:00"), "CHAT", "model-b", null, "assistant", "conv", 50, 10, 0),
            ),
            rows,
        )
    }

    private fun androidx.sqlite.db.SupportSQLiteDatabase.insertNode(
        id: String,
        index: Int,
        messages: String,
    ) {
        execSQL(
            "INSERT INTO message_node (id, conversation_id, node_index, messages, select_index) VALUES (?, 'conv', ?, ?, 0)",
            arrayOf<Any?>(id, index, messages),
        )
    }

    private fun epochMillis(localDateTime: String): Long =
        LocalDateTime.parse(localDateTime).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
