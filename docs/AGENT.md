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
| `workspace` | shell в proot, фоновые процессы, файлы песочницы — не тумблер: включается привязкой рабочей среды к ассистенту |
| `ssh` | команды, SFTP, сохранённые хосты |
| `browser` | навигация, чтение страницы, клики, eval JS |
| `shizuku` | shell с привилегиями без root |
| `telegram` | управление ботом из чата |
| `media` | воспроизведение, сканер медиа, громкость |
| `cron`, `workflow` | создание расписаний и автоматизаций из чата |

Таблица — про крупные группы; в `LocalToolOption` их 47, и в ней же живут
`javascript_engine`, `time_info`, `clipboard`, `tts`, `ask_user`, `chart_display`,
`battery`, `audio_info`, `wifi_info`, `sensors`, `storage_info`, `toast`,
`notification`, `share`, `torch`, `vibrate`, `brightness`, `volume`, `media_scanner`,
`download`, `location`, `camera_photo`, `mic_recorder`, `speech_to_text`, `fingerprint`,
`app_launcher`, `termux`, `notification_listener`, `mcp_control`, `external_automation`,
`reliability`, `sub_agents`, `cost_guards`, `skill_import`, `js_skills`,
`system_intents`, `wallpaper`, `external_storage`, `archive`, `keyboard_control`,
`phone_use`. Плюс три набора, которые тумблерами не управляются: `workspace_*` (по
привязке рабочей среды), `mcp__*` (по включённым MCP-серверам) и `search_web` /
`scrape_web` / `web_fetch` / `web_extract` (по настройкам поиска).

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

## Песочница

`workspace_shell` — не Termux и не Shizuku: команда запускается в PRoot поверх
установленного Rootfs (пресет — `ubuntu-base-24.04.3-base-arm64.tar.gz`). Реальный процесс идёт
под uid приложения; `--root-id` только подменяет идентичность внутри (`USER=root`,
`HOME=/root`), root на телефоне это не даёт. Сеть не изолирована — доступно всё, что
умеет само приложение; `RootfsPatcher` при каждом запуске переписывает
`etc/resolv.conf`, `etc/hosts`, `etc/hostname`, `default/locale` и добавляет
android-GID'ы в `etc/group`.

Что монтируется (`-b`, `ProotShellRunner.prootArgs`):

| что | куда | режим |
|---|---|---|
| файлы рабочей среды `files/workspaces/<root>/files` | `/workspace` | запись, cwd по умолчанию |
| скиллы приложения | `/skills` | запись |
| встроенные скиллы | `/builtin_skills` | только чтение |
| выгрузка длинных ответов инструментов | `/tool_outputs` | только чтение |
| вложения из чата | `/upload` | только чтение |
| каталоги внешней памяти из настроек рабочей среды | тот же абсолютный путь | по настройке каталога |
| `/dev`, `/proc`, `/sys` телефона | те же пути | только чтение |

Дальше Rootfs ничего не видит: `/data/data/...`, чужие приложения и внутренняя память
телефона недоступны, пока каталог не примонтирован вручную.

Ограничения и числа:

- **Rootfs обязателен.** Признак готовности — `/bin/sh` внутри Rootfs; пока
  `WorkspaceShellStatus != READY`, `ChatToolFactory` не отдаёт ни одного `workspace_*`
  инструмента, и модель просто не знает, что песочница есть.
- **Подтверждение.** `workspace_shell` и `workspace_run_background` по умолчанию
  спрашивают разрешение (`WorkspaceToolDefaultApprovals`), снимается тумблером в
  настройках самой рабочей среды. Глобальный «Always allow» на `workspace_*` не
  действует — `ChatService.isToolAutoApproved` явно отсекает этот префикс. Снимают его
  YOLO-режим, «Разрешить в этом чате», тумблер рабочей среды и headless-прогоны без
  канала подтверждения (cron, субагенты, workflow, external automation). Telegram не
  headless в этом смысле: у бота свой inline-аппрув, и YOLO его тоже не обходит.
- **HARDLINE.** `workspace_shell` / `workspace_run_background` проходят через тот же
  `HardlineCommandGuard`, что и Termux: `rm -rf /`, `mkfs`, `dd` на блочное устройство,
  fork-бомбы, `shutdown`/`reboot`, `base64 | sh` отклоняются до подтверждения.
- **Таймауты.** `timeout` у `workspace_shell` — 30 с по умолчанию (тот же дефолт, что у
  файловых операций), потолок 600 с; сверху общий бюджет хода 10 минут
  (`ToolRuntimeLimits.turnBudgetMs`). Отмена корутины реально убивает proot
  (`runInterruptible` → `terminateProot`), а не оставляет его висеть.
- **Вывод.** 128 КиБ на поток (`MAX_OUTPUT_CHARS`), дальше `truncated=true`; ответ
  инструмента сверх 32 КиБ целиком уезжает в `/tool_outputs/<uuid>.txt` с превью.
- **Фон.** `run_in_background` — это `BackgroundShellManager`: до 5 процессов на беседу,
  чтение отдаёт 16 КиБ с отметкой `skippedBytes`, лог лежит в
  `/tmp/rikkahub/background/<id>.log` внутри Rootfs. Процесс, оставленный через `&`
  внутри обычного вызова, умирает вместе с ним (`--kill-on-exit`).
- **Чего нет.** chroot и namespaces не создаются, mount внутри песочницы не сделать,
  `/tmp` в Rootfs чистится при старте приложения, а на внешней памяти (FUSE) ломаются
  жёсткие и символьные ссылки — PRoot'овский `link2symlink` при неудаче переименовывает
  оригинал в скрытый `.l2s.*`. Поэтому промпт отправляет `git` и сборки в `/workspace`.
- **Файловые инструменты.** `workspace_write_file` / `_edit_file` / `_create_folder`
  живут только у локальной рабочей среды (`WorkspaceCapabilities.fileWriteTools`); в
  SSH-рабочей среде писать можно только через shell.

Результат — обычная карточка в чате: заголовок из `description`, до 8 строк вывода,
полный stdout/stderr по тапу (`ShellToolUI`). Живого терминала из инструмента нет;
интерактивный терминал поднимается со страницы рабочей среды через
`ProotShellRunner.terminalLaunch`.

## Оформление

Единственная точка, где интерфейс «выбирает себя», — `DesignTokens.of(appearance)`
(`ui/design/DesignTokens.kt`). Три языка: `MATERIAL3` (плоская база), `LIQUID_GLASS`
(стекло с преломлением) и `MINIMAL` (одна заливка и волосяная обводка). Экраны
получают готовый `DesignTokens` из `LocalDesign` и не знают, какой язык включён;
`if (language == …)` допустим только внутри токенов.

Стекло (`ui/components/glass/`) сводится к `GlassPolicy`: `GlassScope`
(`OFF/BARS/SURFACES/FULL`) × `glassLevel` (0–3) → как рисовать конкретную
поверхность. Преломление считает AGSL-шейдер (`LiquidGlassShader.kt`): SDF-нормаль,
сдвиг фона по краю, дисперсия, specular. Нужен API 33+; ниже — деградация до мягкой
подложки. Фон рисуется двумя снапшотами (`SceneBackdrop`: `chrome` и `page`), потому
что карточки в контенте должны сэмплировать фон страницы, а не собственный прошлый
кадр.

Стекло различается не только толщиной, но и целью (`GlassTarget`). Панели (`BAR`) и
карточки (`CARD`) получают настоящий сэмпл; `CONTROL` — кнопки, переключатели, чипы,
строки меню — уровень до 2 и `TINT` без сэмпширующего слота: контролов на экране
десятки, и каждая с настоящим преломлением съедала бы бюджет кадра, который нужен
карточкам. Поэтому на кнопках стекло — цвет, кромка и specular, а не линза; попапы и
снекбар тинтуют по другой причине — они живут в своём окне и снапшот страницы им не
виден. Обёртки drop-in лежат в `ui/components/ui/Glass*.kt` и повторяют сигнатуры
Material.

**Две грабли рендера.** Тело стекла нельзя рисовать внутри `onDrawSurface`: там `size` —
это пространство записи бэкдропа, а не размер узла, поэтому `Path` растягивается на весь
холст и по экрану идут линии и дуги. Тело рисуется слоем на самом узле
(`Modifier.glassBodyLayer`, `drawWithCache`), клип двойной — по габаритам узла и по
`shape.createOutline`. Кромка рисуется дугами скруглений, а не обводкой периметра: обводка
даёт рамку по четырём сторонам, а в референсе её нет. На сэмплирующих поверхностях контур
рисует только шейдер (`borderAlpha = 0` при `shaderOptics`), иначе кольцо двоится.

Оверлеи: `ui/design/OverlayHost.kt` — одно окно поверх контента для шитов и диалогов
(инсеты, бэк-навигация, высота с учётом IME), снаружи читается через `LocalOverlayHost`.
Хост обязан стоять **внутри** `CompositionLocalProvider`: слот компонуется в области
хоста и провайдеры ниже по дереву не наследует — иначе шит падает на
`IllegalStateException: Not provided`.

`AppearanceSetting` (`data/datastore/`) хранит плотность (0.9/1.0/1.1×), скругления
0–200 % (`theme/Corner.kt` накладывает множитель на `MaterialTheme.shapes`),
контраст, `glassLevel`/`glassScope`, шрифт (`InterfaceFont`: системный,
Google Sans Flex, Onest, Golos Text), табличные цифры (`tnum`), виброотклик и
аватар/список. `Type.kt` собирает `FontFamily` из вариативных шрифтов в APK, а
`Typography.withAppearance()` применяет шрифт и `tnum` ко всей шкале.

Виброотклик отправляется напрямую через `VibratorManager` (фолбэк — `Vibrator`):
`performHapticFeedback` — канал системных откликов касания, его фильтруют MIUI, OneUI
и ColorOS, и приложение молчало без ошибки. В настройках есть диагностика: есть ли
вибратор, уровень, какой движок выбран и что вернула последняя отправка
(`ui/modifier/Feedback.kt`).

Правило: язык интерпретирует значения, но не владеет ими. `normalized()` не смотрит
на `designLanguage`, `withProfileOf()` вызывается только из UI при смене языка — иначе
переключение туда-обратно теряет настройки пользователя.

Мастер первого запуска — `ui/pages/onboarding/`: шаги `Welcome → Language → Appearance
→ Providers → Check → Done`, маскот `RikkaMascot` на Canvas, прогресс в
`OnboardingStore`. Вход заново — `OnboardingEntry` из настроек.

Провайдеры: шит «Добавить провайдера» (`SettingProviderPage.kt`) держит список готовых
(`QuickAddProvider`: OpenAI, Gemini, Claude, Grok, DeepSeek, OpenRouter, ChatGPT-подписка)
с хостом и стартовой моделью; подстановка значений и плашка «вставить из буфера» — в
`ProviderConfigure.kt`, там же `providerErrorAdvice()` переводит `401/403`, `429`,
`404` и сетевые ошибки в действие вместо кода. Рикка появляется и вне мастера: в пустом
списке провайдеров (`ProviderEmptyState`) и при отсутствии модели, той же репликой, что
на шаге мастера.

## Синхронизация с upstream

Форк живёт ступенчатыми мержами через теги upstream:

```
2.5.1 → 2.5.2 → 2.5.6 → 3.0.0 → 3.1.2 → 3.2.0 → 3.3.4
```

Так конфликты приходят мелкими порциями, и каждый шаг проверяется компиляцией.
Правило: апстрим — источник багфиксов, форк — источник агентских фич; терять
нельзя ни то, ни другое.
