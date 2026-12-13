# Агентный слой

Этот форк добавляет к RikkaHub агентскую надстройку: приложение не только
переписывается с моделью, но и выполняет действия — на телефоне, в файловой
системе, в Linux-окружении, в браузере и на удалённых серверах.

Всё ниже — описание того, что лежит поверх upstream. Код upstream не менялся там,
где это было возможно: агентские каталоги (`workflow/`, `subagent/`, `browser/`,
`automation/`, `shizuku/`, `reliability/`, `costguards/`) — отдельные «острова»,
их апстрим не трогает.

## Устройство

```
ai/
  agent/                   движок одного хода из upstream: AgentRequest, runAgent,
                           AgentLoop, RetryPolicy
app/
  data/ai/
    GenerationLoop.kt      адаптер над runAgent: хуки, стрим-чанки, ретраи
    agent/
      AgentToolGuards.kt   аппрув, hardline, loop-guard, wall-clock, обрезка вывода
      StreamGuards.kt      ретраи стрима и детект пустого стрима
    tools/
      LocalTools.kt        реестр групп инструментов (sealed class LocalToolOption)
      ChatToolFactory.kt   полный набор тулов на один ход
      HardlineCommandGuard.kt
      local/               реализация инструментов (79 файлов, ~136 тулов)
  workflow/                триггеры (19) и условия (14) для автоматизаций
  service/
    CronJobScheduler       расписания (cron + @every Ns)
    ConversationInbox      очередь входящих сообщений и runtime-событий
    TelegramBotService
  browser/                 встроенный браузер, которым управляет модель
  subagent/                субагенты с отдельным контекстом и моделью
  shizuku/                 shell через Shizuku, без root
  phoneuse/                управление экраном через accessibility
local-llm/                 LiteRT: локальные модели на устройстве
llama-cpp/                 JNI-обёртка llama.cpp (git submodule)
workspace/                 proot-песочница, файлы, фоновые процессы, SSH-бэкенд
terminal/                  терминал из termux-app; транспорт — локальный pty или SSH
ui/                        переиспользуемые Compose-компоненты без логики приложения
mediagen/                  генерация медиа
oauth/                     OAuth-провайдеры для аккаунтов
```

## Один ход генерации

Цикл «модель → тулы → модель» живёт в `:ai`: `runAgent` (`ai/src/main/java/me/rerere/ai/agent/Agent.kt`)
поднимает `AgentLoop`, который ведёт шаги, встаёт на паузу у `AwaitingApproval`,
возобновляется после рестарта, держит лимит шагов и пишет результаты тулов в ту же
ассистентскую мессагу.

Форк этот цикл не переписывает. Всё, чего нет в upstream, собрано в адаптере
`GenerationLoop`:

- `guardedTools` — политика аппрува (`needsApproval`), loop-guard, wall-clock на тул,
  обрезка вывода; hardline и `executionStartedAt` — в `prepareToolForExecution`;
- `prepareStep` — системный промпт, контекст, компакция, логирование запроса,
  возврат foreground-сервиса перед каждым запросом;
- `shouldContinue` — мягкое завершение хода по времени и по числу срабатываний loop-guard;
- `RetryingProvider` + `RetryPolicy` — ретраи стрима и детект пустого стрима.

Наружу отдаётся прежний `GenerationChunk.Messages`, поэтому `ChatService` про смену
движка не знает.

## Инструменты

Реестр — `LocalToolOption` в `LocalTools.kt`, каждая группа включается отдельно в
настройках ассистента. По умолчанию **всё выключено**.

| группа | что делает |
|---|---|
| `screen` | тапы, свайпы, скролл, скриншоты, дерево окон — через `RikkaAccessibilityService` |
| `sms`, `contacts`, `telephony` | чтение и отправка SMS, журнал вызовов, контакты |
| `nfc` | чтение и запись NDEF-меток |
| `keystore` | генерация ключей, подпись, шифрование в Android Keystore |
| `files` | файловый менеджер, SAF-деревья, архивы |
| `workspace` | shell в proot, фоновые процессы, файлы песочницы |
| `ssh` | команды, SFTP, сохранённые хосты |
| `browser` | навигация, чтение страницы, клики, eval JS |
| `shizuku` | shell с привилегиями без root |
| `telegram` | управление ботом из чата |
| `media` | воспроизведение, сканер медиа, громкость |
| `cron`, `workflow` | создание расписаний и автоматизаций из чата |

Полный набор на один ход собирает `ChatToolFactory`: память, поиск, локальные
тулы, недавние чаты, workspace, скиллы и MCP.

## Безопасность — три слоя

1. **Инструмент выключен по умолчанию.** Пока пользователь не включил группу в
   настройках ассистента, инструмента для модели не существует.
2. **Подтверждение на вызов.** Изменяющие операции спрашивают разрешение; политика
   задаётся в `ToolApprovalDefaults`, за Granted-ответы отвечает
   `ToolApprovalAllowList` (скоуп на чат / ассистента).
3. **HARDLINE.** `HardlineCommandGuard` — безусловный фильтр, который не
   обходится ни подтверждением, ни allow-list. Проверяется до подтверждения и
   повторно на resume-пути. Режет `rm -rf /`, `mkfs`, `dd` на блочные устройства,
   fork-бомбы, `shutdown/reboot`, `eval $(...)`, `base64 | sh` и подобное; отдельный
   список — для `browser_eval_js`.

Дополнительно: веб-запросы не ходят в приватные сети (проверка на этапе DNS),
API-ключи и пароли не попадают в логи, облачные бэкапы пропускают учётные данные,
Telegram-бот игнорирует всех, кроме allow-list.

## Хранение

Room, схема форка ушла с 25 до **34**. Добавлены `scheduled_jobs`,
`scheduled_job_runs`, `ssh_hosts`, `telegram_chats`, `workflows`, `workflow_runs`,
`agent_runs`, `conversation_compaction`, `conversation_folder`, `translation_history`,
`workspaces`, `memory_file`, `memory_consolidation`, медиа-таблицы и `usage_record`.

Часть миграций написана руками (`Migration_23_24` — леджер `agent_runs`,
`Migration_30_31`, `Migration_31_32`, `Migration_32_33`, `Migration_33_34`), чтобы
не падать на базе из upstream-бэкапа; остальные — автоматические.

`ImportedDatabaseReconciler` восстанавливает базу из бэкапа upstream-формата: DDL и
identity-hash в нём скопированы из `app/schemas/.../31.json` (базовая upstream-схема),
а `EXPECTED_VERSION` держит текущую версию форка. При бампе версии менять оба места.

Входящие сообщения до попадания в историю лежат в `ConversationInbox`: очередь
пользовательских сообщений и runtime-событий (например, завершение фоновой команды).
Событие, пришедшее во время генерации, вставляется перед следующим запросом модели;
на паузе — открывает отдельный ход. Отсюда же берутся `MessageQueuePanel` и `/stop`.

## Локальные модели

- `:local-llm` — LiteRT, каталог моделей, скачивание, GPU-ускорение. Версия
  `litertlm` закреплена на 0.13.1: 0.14.0 убирает `libLiteRtClGlAccelerator.so` и
  переезжает на Vulkan, который Adreno 6xx не принимает.
- `:llama-cpp` — GGUF через llama.cpp, OpenCL выключен.
- AICore — Gemini Nano на Pixel 8/9/10+.

## Расписания и автоматизации

`WorkflowEngine` держит 19 триггеров (Wi-Fi, Bluetooth, наушники, геозона, запуск
приложения, уведомление, зарядка, экран, время) и 14 условий (порог батареи,
восход/закат, день недели, активное приложение). `CronJobScheduler` — 5-польный
cron плюс `@every Ns`, переживает перезагрузку и battery saver, режимы `llm`
(модель думает в рантайме) и `direct` (заранее заданные действия без токенов).

## Рабочая среда и SSH

`workspace/` даёт proot-песочницу: файлы, shell, фоновые процессы. Бэкенд
абстрагирован (`WorkspaceBackend`): локальный proot и удалённый SSH
(`SshWorkspaceBackend`) взаимозаменяемы, поэтому терминал, файловый менеджер и
инструменты работают одинаково в обоих случаях.

`:terminal` — терминал из termux-app. `TerminalSession` общается с миром через
`TerminalTransport`: локальные сессии идут через `LocalPtyTransport`, SSH-сессии —
через `SshTerminalTransport` в app-модуле.

Сохранённые SSH-хосты (пароль, приватный ключ, парольная фраза) шифруются
`SshSecretCipher`: AES/GCM, ключ в Android Keystore, в базе — `ssh1:` + base64(iv ||
ciphertext). Строки старого формата без префикса читаются как есть и
перезаписываются зашифрованными при следующем сохранении. Бэкап, восстановленный на
другом устройстве, эти строки расшифровать не может — это осознанно.

## Оформление

`AppearanceSetting` — шрифт интерфейса (`InterfaceFont`: системный, Google Sans Flex,
Onest, Golos Text), табличные цифры (`tnum`), а также пресеты тем, glass-поверхности
и motion. `Type.kt` собирает `FontFamily` из вариативных шрифтов в APK;
`Typography.withAppearance()` применяет шрифт и `tnum` ко всей шкале, а при
выключенных настройках возвращает исходный объект.

## Синхронизация с upstream

Форк живёт ступенчатыми мержами через теги upstream:

```
2.5.1 → 2.5.2 → 2.5.6 → 3.0.0 → 3.1.2 → 3.2.0 → 3.3.4
```

Так конфликты приходят мелкими порциями, и каждый шаг проверяется компиляцией.
Правило: апстрим — источник багфиксов, форк — источник агентских фич; терять
нельзя ни то, ни другое.
