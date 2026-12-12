package me.rerere.rikkahub.data.db.migrations

import android.util.Log
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import me.rerere.rikkahub.data.db.DatabaseMigrationTracker

private const val TAG = "Migration_31_32"

/**
 * v31 → v32 — апстримный шаг 3.1.2 «usage_record», съехавший на единицу вперёд.
 *
 * В апстриме это их собственная `Migration_30_31`: они добавили таблицу `usage_record`
 * (журнал расхода токенов на каждый запрос) и бэкфилл из уже сохранённых сообщений. У форка
 * номер 31 был занят сводной миграцией [Migration_30_31], поэтому весь апстримный хвост
 * сдвинут на один шаг: их `30 -> 31` стал нашим `31 -> 32`, их `31 -> 32` — нашим `32 -> 33`.
 *
 * Бэкфилл считается только для пустой таблицы. Причина — та же, что и в [Migration_30_31]:
 * сюда может прийти восстановленная апстримная база, которую [ImportedDatabaseReconciler]
 * уже проштамповал как 31 (и которая уже несёт свои строки `usage_record`). Повторный
 * INSERT в таком случае удвоил бы статистику, поэтому «таблица пустая» = «строк ещё нет».
 *
 * Форковых таблиц шаг не касается.
 */
val Migration_31_32 = object : Migration(31, 32) {
    override fun migrate(db: SupportSQLiteDatabase) {
        Log.i(TAG, "migrate: start migrate from 31 to 32 (usage records)")
        DatabaseMigrationTracker.onMigrationStart(31, 32)
        db.beginTransaction()
        try {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `usage_record` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`created_at` INTEGER NOT NULL, `source` TEXT NOT NULL, `provider_id` TEXT, `model_id` TEXT, " +
                    "`model_name` TEXT, `assistant_id` TEXT, `conversation_id` TEXT, " +
                    "`prompt_tokens` INTEGER NOT NULL, `completion_tokens` INTEGER NOT NULL, " +
                    "`cached_tokens` INTEGER NOT NULL)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_usage_record_created_at` ON `usage_record` (`created_at`)")

            if (isUsageRecordEmpty(db)) {
                db.execSQL(
                    """
                    INSERT INTO usage_record (
                        created_at, source, provider_id, model_id, model_name, assistant_id, conversation_id,
                        prompt_tokens, completion_tokens, cached_tokens
                    )
                    SELECT
                        COALESCE(
                            CAST(strftime('%s', substr(json_extract(j.value, '$.createdAt'), 1, 19), 'utc') AS INTEGER) * 1000,
                            c.create_at
                        ),
                        'CHAT',
                        NULL,
                        json_extract(j.value, '$.modelId'),
                        json_extract(j.value, '$.modelSnapshot.modelId'),
                        c.assistant_id,
                        mn.conversation_id,
                        COALESCE(json_extract(j.value, '$.usage.promptTokens'), 0),
                        COALESCE(json_extract(j.value, '$.usage.completionTokens'), 0),
                        COALESCE(json_extract(j.value, '$.usage.cachedTokens'), 0)
                    FROM message_node mn
                    JOIN ConversationEntity c ON c.id = mn.conversation_id,
                        json_each(CASE WHEN json_valid(mn.messages) THEN mn.messages ELSE '[]' END) j
                    WHERE json_extract(j.value, '$.role') = 'assistant'
                        AND json_type(j.value, '$.usage') = 'object'
                        AND (
                            COALESCE(json_extract(j.value, '$.usage.promptTokens'), 0) > 0
                            OR COALESCE(json_extract(j.value, '$.usage.completionTokens'), 0) > 0
                        )
                    """.trimIndent()
                )
            }
            db.setTransactionSuccessful()
            Log.i(TAG, "migrate: migrate from 31 to 32 success")
        } finally {
            db.endTransaction()
            DatabaseMigrationTracker.onMigrationEnd()
        }
    }
}

private fun isUsageRecordEmpty(db: SupportSQLiteDatabase): Boolean {
    db.query("SELECT 1 FROM `usage_record` LIMIT 1").use { cursor ->
        return !cursor.moveToFirst()
    }
}
