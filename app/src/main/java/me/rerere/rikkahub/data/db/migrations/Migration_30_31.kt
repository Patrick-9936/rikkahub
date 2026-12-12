package me.rerere.rikkahub.data.db.migrations

import android.util.Log
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import me.rerere.rikkahub.data.db.DatabaseMigrationTracker
import me.rerere.rikkahub.data.model.MemoryFile

private const val TAG = "Migration_30_31"

/**
 * v30 → v31 — единственный шаг, который несёт всё форковое поверх апстримной базы.
 *
 * После мержа upstream 3.0.0 (схема у них выросла 25 -> 30) форк и апстрим занимают один
 * и тот же числовой ряд [26, 30], но наполняют его по-разному, поэтому в 31-ю версию
 * пришлось сложить сразу два набора изменений:
 *
 * - апстримные таблицы `media_creation_*`, `memory_file`, `memory_consolidation`,
 *   `translation_history`, колонка `ConversationEntity.config` и колонка
 *   `workspaces.shell_compatibility_mode` (её апстрим добавил у себя тоже, в 30-й);
 * - форковые таблицы `scheduled_jobs`, `scheduled_job_runs`, `ssh_hosts`, `telegram_chats`,
 *   `workflows`, `workflow_runs`, `agent_runs`, `conversation_compaction`, `conversation_folder`,
 *   `workspaces` и колонки `ConversationEntity.chat_model_id` / `workspace_cwd` / `folder_id`.
 *
 * Миграция сознательно написана как идемпотентный догоняющий шаг, а не как линейный набор
 * ALTER-ов. Причина в том, что на вход сюда могут прийти три разных файла:
 *
 * 1. апстримная база из бэкапа (в ней нет ни одной форковой таблицы, зато все апстримные
 *    колонки уже на месте) — [ImportedDatabaseReconciler] ставит ей user_version 30;
 * 2. форковая база, у которой шаги 26…30 прошли по форковой нумерации и потому могли
 *    пропустить чужие шаги (см. комментарий в AppDatabase у autoMigrations);
 * 3. честно прошедшая весь путь 25 -> 30 база, где уже есть всё.
 *
 * Каждый DDL ниже — `IF NOT EXISTS`, каждая колонка проверяется через `PRAGMA table_info`,
 * поэтому повторный прогон ничего не ломает, а «дырки» от пункта 2 закрываются здесь.
 * Это тот же приём, что и в прежней версии этого файла (issue #105: безусловный
 * `ADD COLUMN` для `shell_compatibility_mode` уронил приложение на каждом запуске).
 */
val Migration_30_31 = object : Migration(30, 31) {
    override fun migrate(db: SupportSQLiteDatabase) {
        Log.i(TAG, "migrate: start migrate from 30 to 31 (merged 3.0.0 schema)")
        DatabaseMigrationTracker.onMigrationStart(30, 31)
        db.beginTransaction()
        try {
            CREATE_TABLES.forEach(db::execSQL)
            ADDED_COLUMNS.forEach { (table, column, ddl) ->
                if (hasTable(db, table) && !hasColumn(db, table, column)) {
                    db.execSQL(ddl)
                }
            }
            portLegacyMemories(db)
            CREATE_INDICES.forEach(db::execSQL)
            db.setTransactionSuccessful()
            Log.i(TAG, "migrate: migrate from 30 to 31 success")
        } finally {
            db.endTransaction()
            DatabaseMigrationTracker.onMigrationEnd()
        }
    }
}

/**
 * Все таблицы итоговой схемы 31, которых может не быть в апстримной базе (или в форковой,
 * прошедшей чужую нумерацию). Порядок важен для внешних ключей: родитель раньше ребёнка.
 * Строки байт-в-байт совпадают с `createSql` из
 * app/schemas/me.rerere.rikkahub.data.db.AppDatabase/31.json.
 */
private val CREATE_TABLES = listOf(
    "CREATE TABLE IF NOT EXISTS `workspaces` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `root` TEXT NOT NULL, `shell_status` TEXT NOT NULL, `created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `last_access_at` INTEGER, `tool_approvals` TEXT NOT NULL DEFAULT '{}', `shell_compatibility_mode` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`))",
    "CREATE TABLE IF NOT EXISTS `conversation_folder` (`id` TEXT NOT NULL, `assistant_id` TEXT NOT NULL, `name` TEXT NOT NULL, `sort_index` INTEGER NOT NULL DEFAULT 0, `create_at` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "CREATE TABLE IF NOT EXISTS `conversation_compaction` (`conversation_id` TEXT NOT NULL, `summary` TEXT NOT NULL, `tail_start_node_id` TEXT, `source_end_node_id` TEXT NOT NULL, `summary_model_id` TEXT NOT NULL, `is_auto` INTEGER NOT NULL, `source_token_estimate` INTEGER NOT NULL, `created_at` INTEGER NOT NULL, PRIMARY KEY(`conversation_id`), FOREIGN KEY(`conversation_id`) REFERENCES `ConversationEntity`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE TABLE IF NOT EXISTS `scheduled_jobs` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `prompt` TEXT, `assistantId` TEXT NOT NULL, `scheduleType` TEXT NOT NULL, `atUnixMs` INTEGER, `intervalSeconds` INTEGER, `enabled` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, `lastRunAtMs` INTEGER, `nextRunAtMs` INTEGER, `mode` TEXT NOT NULL DEFAULT 'llm', `actionsJson` TEXT, `cronExpression` TEXT, `timezone` TEXT, `startAtUnixMs` INTEGER, `endAtUnixMs` INTEGER, `maxRuns` INTEGER, `runsSoFar` INTEGER NOT NULL DEFAULT 0, `catchup` TEXT NOT NULL DEFAULT 'fire_once', `description` TEXT, `tags` TEXT, PRIMARY KEY(`id`))",
    "CREATE TABLE IF NOT EXISTS `scheduled_job_runs` (`id` TEXT NOT NULL, `jobId` TEXT NOT NULL, `mode` TEXT NOT NULL, `scheduledAtMs` INTEGER NOT NULL, `startedAtMs` INTEGER NOT NULL, `finishedAtMs` INTEGER, `outcome` TEXT NOT NULL, `conversationId` TEXT, `errorMessage` TEXT, PRIMARY KEY(`id`))",
    "CREATE TABLE IF NOT EXISTS `ssh_hosts` (`name` TEXT NOT NULL, `host` TEXT NOT NULL, `port` INTEGER NOT NULL, `user` TEXT NOT NULL, `password` TEXT, `privateKey` TEXT, `passphrase` TEXT, `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`name`))",
    "CREATE TABLE IF NOT EXISTS `telegram_chats` (`chatId` INTEGER NOT NULL, `conversationId` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL, `lastMessageAtMs` INTEGER NOT NULL, PRIMARY KEY(`chatId`))",
    "CREATE TABLE IF NOT EXISTS `workflows` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `description` TEXT, `enabled` INTEGER NOT NULL DEFAULT 1, `definitionJson` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, `lastRunAtMs` INTEGER, `lastRunStatus` TEXT, `lastRunError` TEXT, `runsTodayCount` INTEGER NOT NULL DEFAULT 0, `runsTodayDate` TEXT NOT NULL DEFAULT '', PRIMARY KEY(`id`))",
    "CREATE TABLE IF NOT EXISTS `workflow_runs` (`rowId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `workflowId` TEXT NOT NULL, `firedAtMs` INTEGER NOT NULL, `status` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `errorMessage` TEXT)",
    "CREATE TABLE IF NOT EXISTS `agent_runs` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `domain_id` TEXT NOT NULL, `parent_run_id` TEXT, `status` TEXT NOT NULL, `created_at_ms` INTEGER NOT NULL, `updated_at_ms` INTEGER NOT NULL, `started_at_ms` INTEGER, `finished_at_ms` INTEGER, `last_error` TEXT, `metadata_json` TEXT, PRIMARY KEY(`id`))",
    "CREATE TABLE IF NOT EXISTS `media_creation_session` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `draft` TEXT NOT NULL, `create_at` INTEGER NOT NULL, `update_at` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "CREATE TABLE IF NOT EXISTS `media_creation_node` (`id` TEXT NOT NULL, `session_id` TEXT NOT NULL, `selected_record_id` TEXT NOT NULL, `create_at` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`session_id`) REFERENCES `media_creation_session`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE TABLE IF NOT EXISTS `media_creation_record` (`id` TEXT NOT NULL, `session_id` TEXT NOT NULL, `node_id` TEXT NOT NULL, `provider_id` TEXT NOT NULL, `provider_name` TEXT NOT NULL, `model_id` TEXT NOT NULL, `kind` TEXT NOT NULL, `prompt` TEXT NOT NULL, `params` TEXT NOT NULL, `inputs` TEXT NOT NULL, `status` TEXT NOT NULL, `task_id` TEXT, `error` TEXT, `outputs` TEXT NOT NULL, `create_at` INTEGER NOT NULL, `update_at` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`session_id`) REFERENCES `media_creation_session`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`node_id`) REFERENCES `media_creation_node`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE TABLE IF NOT EXISTS `memory_file` (`assistant_id` TEXT NOT NULL, `path` TEXT NOT NULL, `content` TEXT NOT NULL, `updated_at` INTEGER NOT NULL, PRIMARY KEY(`assistant_id`, `path`))",
    "CREATE TABLE IF NOT EXISTS `memory_consolidation` (`conversation_id` TEXT NOT NULL, `consolidated_at` INTEGER NOT NULL, PRIMARY KEY(`conversation_id`), FOREIGN KEY(`conversation_id`) REFERENCES `ConversationEntity`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE TABLE IF NOT EXISTS `translation_history` (`id` TEXT NOT NULL, `source_text` TEXT NOT NULL, `translated_text` TEXT NOT NULL, `target_language` TEXT NOT NULL, `model_id` TEXT NOT NULL, `create_at` INTEGER NOT NULL, PRIMARY KEY(`id`))",
)

/**
 * Колонки, которые один из двух рядов добавил позже другого, поэтому конкретная база может
 * их не иметь. Все объявлены с `defaultValue`, так что `ADD COLUMN` безопасен для живых данных.
 */
private val ADDED_COLUMNS = listOf(
    Triple(
        "ConversationEntity", "custom_system_prompt",
        "ALTER TABLE `ConversationEntity` ADD COLUMN `custom_system_prompt` TEXT NOT NULL DEFAULT ''",
    ),
    Triple(
        "ConversationEntity", "workspace_cwd",
        "ALTER TABLE `ConversationEntity` ADD COLUMN `workspace_cwd` TEXT NOT NULL DEFAULT ''",
    ),
    Triple(
        "ConversationEntity", "folder_id",
        "ALTER TABLE `ConversationEntity` ADD COLUMN `folder_id` TEXT NOT NULL DEFAULT ''",
    ),
    Triple(
        "ConversationEntity", "chat_model_id",
        "ALTER TABLE `ConversationEntity` ADD COLUMN `chat_model_id` TEXT NOT NULL DEFAULT ''",
    ),
    Triple(
        "ConversationEntity", "config",
        "ALTER TABLE `ConversationEntity` ADD COLUMN `config` TEXT NOT NULL DEFAULT ''",
    ),
    Triple(
        "workspaces", "shell_compatibility_mode",
        "ALTER TABLE `workspaces` ADD COLUMN `shell_compatibility_mode` INTEGER NOT NULL DEFAULT 0",
    ),
)

/** Индексы схемы 31. `IF NOT EXISTS`, чтобы уже накатанные базы не падали на повторе. */
private val CREATE_INDICES = listOf(
    "CREATE INDEX IF NOT EXISTS `index_ConversationEntity_assistant_id_is_pinned_update_at` ON `ConversationEntity` (`assistant_id`, `is_pinned`, `update_at`)",
    "CREATE INDEX IF NOT EXISTS `index_ConversationEntity_is_pinned_update_at` ON `ConversationEntity` (`is_pinned`, `update_at`)",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_workspaces_root` ON `workspaces` (`root`)",
    "CREATE INDEX IF NOT EXISTS `index_workspaces_updated_at` ON `workspaces` (`updated_at`)",
    "CREATE INDEX IF NOT EXISTS `index_conversation_folder_assistant_id` ON `conversation_folder` (`assistant_id`)",
    "CREATE INDEX IF NOT EXISTS `index_scheduled_jobs_enabled` ON `scheduled_jobs` (`enabled`)",
    "CREATE INDEX IF NOT EXISTS `index_scheduled_job_runs_jobId_startedAtMs` ON `scheduled_job_runs` (`jobId`, `startedAtMs`)",
    "CREATE INDEX IF NOT EXISTS `index_scheduled_job_runs_jobId_outcome` ON `scheduled_job_runs` (`jobId`, `outcome`)",
    "CREATE INDEX IF NOT EXISTS `index_workflow_runs_workflowId_firedAtMs` ON `workflow_runs` (`workflowId`, `firedAtMs`)",
    "CREATE INDEX IF NOT EXISTS `idx_runs_status` ON `agent_runs` (`status`)",
    "CREATE INDEX IF NOT EXISTS `idx_runs_kind_dom` ON `agent_runs` (`kind`, `domain_id`)",
    "CREATE INDEX IF NOT EXISTS `idx_runs_parent` ON `agent_runs` (`parent_run_id`)",
    "CREATE INDEX IF NOT EXISTS `idx_runs_updated_at` ON `agent_runs` (`updated_at_ms`)",
    "CREATE INDEX IF NOT EXISTS `index_media_creation_node_session_id` ON `media_creation_node` (`session_id`)",
    "CREATE INDEX IF NOT EXISTS `index_media_creation_record_session_id` ON `media_creation_record` (`session_id`)",
    "CREATE INDEX IF NOT EXISTS `index_media_creation_record_node_id` ON `media_creation_record` (`node_id`)",
    "CREATE INDEX IF NOT EXISTS `index_translation_history_create_at` ON `translation_history` (`create_at`)",
)

/**
 * Догоняющая конвертация «одна строка = одна память» -> `memory_file`, для баз, которые
 * проскочили апстримный [Migration_27_28] (форковая нумерация отдала 27 -> 28 индексам).
 * Кладём в тот же `profile`, что и 27 -> 28, помечаем строки `[stated]`, как там же.
 *
 * Если `MemoryEntity` нет — шаг ничего не делает. Таблица удаляется: Room после миграции
 * сравнивает набор таблиц с экспортированной схемой и на лишней таблице падает.
 */
private fun portLegacyMemories(db: SupportSQLiteDatabase) {
    if (!hasTable(db, "MemoryEntity")) return

    val memories = linkedMapOf<String, MutableList<String>>()
    db.query("SELECT assistant_id, content FROM MemoryEntity ORDER BY id").use { cursor ->
        while (cursor.moveToNext()) {
            memories.getOrPut(cursor.getString(0)) { mutableListOf() }.add(cursor.getString(1))
        }
    }

    val now = System.currentTimeMillis()
    var migrated = 0
    memories.forEach { (assistantId, contents) ->
        val profile = legacyMemoriesToProfile(contents) ?: return@forEach
        db.execSQL(
            "INSERT OR IGNORE INTO memory_file (assistant_id, path, content, updated_at) VALUES (?, ?, ?, ?)",
            arrayOf<Any?>(assistantId, MemoryFile.PROFILE_PATH, profile, now),
        )
        migrated++
    }
    db.execSQL("DROP TABLE IF EXISTS `MemoryEntity`")
    Log.i(TAG, "migrate: ported $migrated legacy memory stores into memory_file")
}

/** True if [table] exists. */
private fun hasTable(db: SupportSQLiteDatabase, table: String): Boolean {
    db.query(
        "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
        arrayOf(table),
    ).use { cursor ->
        return cursor.moveToFirst()
    }
}

/** True if [table] has a column named [column]. */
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
