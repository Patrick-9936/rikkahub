package me.rerere.rikkahub.data.db.migrations

import android.util.Log
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import me.rerere.rikkahub.data.db.DatabaseMigrationTracker

private const val TAG = "Migration_32_33"

/**
 * v32 → v33 — апстримный шаг 3.1.2 «SSH-воркспейсы», тоже съехавший на единицу вперёд.
 *
 * В апстриме это `AutoMigration(31 -> 32)`: у `workspaces` появились колонки `type`
 * (`LOCAL` / `SSH`, NOT NULL DEFAULT 'LOCAL') и `ssh_config` (nullable TEXT). У форка
 * номера 31 и 32 уже заняты ([Migration_30_31] и [Migration_31_32]), поэтому шаг едет на 33.
 *
 * Написан руками, а не `AutoMigration`, по уроку issue #105: автоматическая миграция
 * безусловно делает `ADD COLUMN` и роняет приложение на каждом запуске, если колонка уже
 * есть. Сюда такая база приходит из восстановленного бэкапа апстрима, который
 * [ImportedDatabaseReconciler] мог проштамповать как 32, уже имея обе колонки. Поэтому
 * каждая колонка проверяется через `PRAGMA table_info` и добавляется только при отсутствии.
 *
 * Форковые таблицы и форковые колонки `workspaces` шаг не трогает.
 */
val Migration_32_33 = object : Migration(32, 33) {
    override fun migrate(db: SupportSQLiteDatabase) {
        Log.i(TAG, "migrate: start migrate from 32 to 33 (ssh workspaces)")
        DatabaseMigrationTracker.onMigrationStart(32, 33)
        db.beginTransaction()
        try {
            if (!hasWorkspaceColumn(db, "type")) {
                db.execSQL("ALTER TABLE `workspaces` ADD COLUMN `type` TEXT NOT NULL DEFAULT 'LOCAL'")
            }
            if (!hasWorkspaceColumn(db, "ssh_config")) {
                db.execSQL("ALTER TABLE `workspaces` ADD COLUMN `ssh_config` TEXT")
            }
            db.setTransactionSuccessful()
            Log.i(TAG, "migrate: migrate from 32 to 33 success")
        } finally {
            db.endTransaction()
            DatabaseMigrationTracker.onMigrationEnd()
        }
    }
}

private fun hasWorkspaceColumn(db: SupportSQLiteDatabase, column: String): Boolean {
    db.query("PRAGMA table_info(`workspaces`)").use { cursor ->
        val nameIndex = cursor.getColumnIndex("name")
        if (nameIndex < 0) return false
        while (cursor.moveToNext()) {
            if (cursor.getString(nameIndex) == column) return true
        }
    }
    return false
}
