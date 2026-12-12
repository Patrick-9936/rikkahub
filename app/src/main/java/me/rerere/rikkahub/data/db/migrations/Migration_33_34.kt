package me.rerere.rikkahub.data.db.migrations

import android.util.Log
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import me.rerere.rikkahub.data.db.DatabaseMigrationTracker

private const val TAG = "Migration_33_34"

/**
 * v33 → v34 — шаг апстрима 3.3.4, сложенный из двух их шагов.
 *
 * У апстрима к 3.3.4 схема дошла так: их `32 -> 33` — это `Migration_32_33` с заменой индекса
 * `message_node` (`conversation_id` -> `conversation_id, node_index`), а их `33 -> 34` — это
 * `AutoMigration(33 -> 34)` с колонкой `workspaces.storage_mounts`. У форка номера 32 и 33 уже
 * заняты ([Migration_31_32] и [Migration_32_33] — SSH-воркспейсы), поэтому оба апстримных
 * изменения приезжают здесь, на 34-ю:
 *
 * 1. индекс `message_node`: форк до 33-й жил на старом односоставном индексе, а сущность
 *    (и апстрим) уже ждут составной — без переноса Room отверг бы схему при открытии базы;
 * 2. колонка `workspaces.storage_mounts` (`TEXT NOT NULL DEFAULT '[]'`, JSON со списком
 *    смонтированных в воркспейс хранилищ).
 *
 * Написано руками, а не `AutoMigration`, по уроку issue #105: автоматическая миграция
 * безусловно делает `ADD COLUMN` и роняет приложение на каждом запуске, если колонка уже
 * есть. Сюда такая база приходит из восстановленного бэкапа апстрима 3.3.4+, который
 * [ImportedDatabaseReconciler] мог проштамповать как 33, уже неся `storage_mounts` (и даже
 * составной индекс). Поэтому колонка проверяется через `PRAGMA table_info`, а все DDL —
 * `IF EXISTS` / `IF NOT EXISTS`: повторный прогон ничего не ломает.
 *
 * Форковые таблицы шаг не трогает.
 */
val Migration_33_34 = object : Migration(33, 34) {
    override fun migrate(db: SupportSQLiteDatabase) {
        Log.i(TAG, "migrate: start migrate from 33 to 34 (message_node index, storage mounts)")
        DatabaseMigrationTracker.onMigrationStart(33, 34)
        db.beginTransaction()
        try {
            // index_message_node_conversation_id -> index_message_node_conversation_id_node_index
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_message_node_conversation_id_node_index` " +
                    "ON `message_node` (`conversation_id`, `node_index`)"
            )
            db.execSQL("DROP INDEX IF EXISTS `index_message_node_conversation_id`")

            // Восстановленная база до-2.3 могла прийти без `workspaces` вовсе; ALTER по
            // несуществующей таблице уронил бы всю транзакцию.
            if (tableExists(db, "workspaces") && !hasColumn(db, "workspaces", "storage_mounts")) {
                db.execSQL(
                    "ALTER TABLE `workspaces` ADD COLUMN `storage_mounts` TEXT NOT NULL DEFAULT '[]'"
                )
            }
            db.setTransactionSuccessful()
            Log.i(TAG, "migrate: migrate from 33 to 34 success")
        } finally {
            db.endTransaction()
            DatabaseMigrationTracker.onMigrationEnd()
        }
    }
}

/** Есть ли колонка [column] в таблице [table]; false и когда самой таблицы нет. */
private fun hasColumn(db: SupportSQLiteDatabase, table: String, column: String): Boolean {
    db.query("PRAGMA table_info(`$table`)").use { cursor ->
        val nameIndex = cursor.getColumnIndex("name")
        if (nameIndex < 0) return false
        while (cursor.moveToNext()) {
            if (cursor.getString(nameIndex) == column) return true
        }
    }
    return false
}

/** Существует ли таблица [table]: `PRAGMA table_info` на отсутствующей таблице пуст. */
private fun tableExists(db: SupportSQLiteDatabase, table: String): Boolean {
    db.query("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(table)).use { cursor ->
        return cursor.moveToFirst()
    }
}
