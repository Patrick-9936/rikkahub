# Карта репозитория

Форк RikkaHub 3.3.4: чат-клиент upstream плюс агентский слой. Модули upstream держим
узнаваемыми, чтобы мержи оставались смотрибельными; новые каталоги — отдельные «острова».

Подробное описание агентского слоя — `docs/AGENT.md`. Здесь — только где что лежит.

## Модули

- **app** — UI, ViewModel, агентский слой, настройки.
- **ai** — абстракция провайдеров и движок одного хода (`ai/agent/`: `AgentRequest`, `runAgent`, `AgentLoop`).
- **common** — утилиты и расширения.
- **document** — разбор PDF, DOCX, PPTX, EPUB.
- **material3** — расширения material-color-utilities для темы.
- **ui** — переиспользуемые Compose-компоненты без логики приложения.
- **search** — SDK поиска (Exa, Tavily, Brave, Bing, SearXNG и остальные).
- **speech** — TTS и ASR.
- **web** — Ktor-сервер и статика собранной `web-ui/`.
- **workspace** — песочница файлов и шелла, SSH-бэкенд.
- **terminal** — терминал из termux-app, транспорт локальный pty или SSH.
- **local-llm** — LiteRT и AICore (Gemini Nano).
- **llama-cpp** — JNI-обёртка llama.cpp (сабмодуль).
- **mediagen** — генерация медиа.
- **oauth** — OAuth-провайдеры аккаунтов (Codex, Gemini, Grok).

## Агентский слой

Всё внутри `app/src/main/java/me/rerere/rikkahub/`:

```
workflow/       триггеры (19), условия (14), БД, исполнение, UI автоматизаций
  trigger/      по файлу на триггер: AppForeground, Battery, Boot, Geofence, Notification, TimeCron
  condition/    ConditionEvaluator, ContextProvider, SolarTimes
  execution/    прогон действия, DirectModeActionRunner рядом в service/
subagent/       субагенты: свой контекст, своя модель, параллельный запуск
browser/        встроенный браузер, которым двигает модель, трейл действий
phoneuse/       управление экраном через accessibility + плавающий оверлей
shizuku/        шелл через Shizuku
automation/     внешний Intent API (Tasker, ADB)
reliability/    сторожевые механизмы фоновой работы
costguards/     бюджеты и обрезка контекста
service/        ChatService, ConversationSession, CronJobScheduler, TelegramBotService,
                BackgroundShellManager, ConversationInbox
data/ai/        GenerationLoop (адаптер над runAgent), agent/ (гварды), transformers/
```

Правило: агентские каталоги upstream не трогает; если правка нужна в файле upstream — правка
минимальная и с комментарием зачем.

## Инструменты

- `data/ai/tools/LocalTools.kt` — реестр групп (`sealed class LocalToolOption`), это единственное
  место, где включается категория.
- `data/ai/tools/ChatToolFactory.kt` — полный набор на один ход.
- `data/ai/tools/local/` — реализация, ~79 файлов, ~136 инструментов.
- `data/ai/tools/HardlineCommandGuard.kt` — безусловный фильтр команд.
- `data/ai/agent/AgentToolGuards.kt` — аппрув, hardline, loop-guard, wall-clock, обрезка вывода.

Новый инструмент = файл в `local/` + строка в `LocalTools.kt` + строка в `ChatToolFactory`.
Категория по умолчанию выключена — иначе ломается первый слой безопасности.

## UI

- `ui/pages/` — экраны по папкам: `chat/`, `setting/`, `extensions/`, `onboarding/`, `history/`.
- `ui/components/` — общие компоненты; `ui/components/ui/` — база (`CardGroup`, `GlassDialog`,
  `GlassSheet`) и drop-in обёртки стекла: `GlassButtons.kt` (`GlassButton`, `GlassFilledTonalButton`,
  `GlassOutlinedButton`, `GlassTextButton`, `GlassFab`, `GlassExtendedFab`, `GlassIconButton`,
  `GlassFilledTonalIconButton`), `GlassControls.kt` (`GlassSwitch`, `GlassFilterChip`),
  `GlassMenus.kt` (`GlassDropdownMenu`, `GlassSnackbar`, `GlassSnackbarHost`). Сигнатуры повторяют
  Material, поэтому замена — одна строка, а не переписывание экрана.
- `ui/theme/` — тема: `Theme.kt` (`MaterialExpressiveTheme`), `Color.kt`, `Type.kt`, `Motion.kt`,
  `Corner.kt`, `Contrast.kt`, `PresetTheme.kt`.

`LocalAppearance` (текущий `AppearanceSetting`) и `LocalDesign` (собранные токены) провайдятся в
`Theme.kt`. Всё, что рисует поверхность, читает токены, а не настройки напрямую.

Две грабли, на которые уже наступали:

- **`CardGroup(content)` — не composable-лямбда**, а обычная `CardGroupScope.() -> Unit`: она
  просто наполняет список элементов. Вызов `@Composable`-функции прямо в `content` роняет сборку.
  Композаблы живут внутри `item(...)`, `switchItem(...)` и их `headlineContent` / `supportingContent`
  / `trailingContent`, либо такой лямбдой, переданной параметром с типом `@Composable () -> Unit`.
  Практический случай: чтение буфера обмена и плашку «вставить» вынесли из `apiKeyItem` наружу.
- **`OverlayHost` — только внутри `CompositionLocalProvider`.** Слот компонуется в области хоста и
  провайдеры, объявленные ниже по дереву, не наследует: `LocalToaster` объявлен как
  `staticCompositionLocalOf { error(...) }`, и хост выше провайдера роняет приложение на
  `IllegalStateException: Not provided`. Место — сразу после `TTSController()`, вокруг `Box` с
  `NavDisplay` (см. `RouteActivity.kt`).

## Дизайн-система

`app/src/main/java/me/rerere/rikkahub/ui/design/`

- `DesignTokens.kt` — `DesignTokens.of(appearance)`: **единственная** точка ветвления по языку
  (`MATERIAL3` / `LIQUID_GLASS` / `MINIMAL`). Новый язык добавляется здесь, а не `if` по экранам.
- `SurfaceRenderer.kt` — как язык рисует поверхность (`Material3SurfaceRenderer`,
  `MinimalSurfaceRenderer`).
- `Background.kt` — `DesignBackground` и `MeshBackground` (градиент + четыре радиальных пятна).
- `OverlayHost.kt` — портал оверлеев: единое окно поверх контента для шитов и диалогов, держит
  инсеты, бэк-навигацию и высоту с учётом IME. Снаружи читается через `LocalOverlayHost`; шит
  попадает в него только с `useOverlayHost = true` (`GlassModalBottomSheet`, `GlassDialog`).
  Правило — хост живёт **внутри** `CompositionLocalProvider`, см. «Две грабли» выше.
- `DesignSurface.kt` — обёртка поверхности, которая спрашивает рендерер.

Скругления — не dp в токенах, а множитель (`ShapeTokens.cornerScaleBase`), который
`theme/Corner.kt` накладывает на `MaterialTheme.shapes`. Иначе ползунок радиуса перестаёт
работать в одном из языков.

## Стекло

`app/src/main/java/me/rerere/rikkahub/ui/components/glass/`

- `GlassPolicy.kt` — решение «в этом scope на этом уровне как рисовать»; `GlassScope`
  (`OFF/BARS/SURFACES/FULL`) × `glassLevel` (0–3) → `GlassPaint`. Компоненты спрашивают только его.
- `LiquidGlass.kt` / `LiquidGlassShader.kt` — AGSL-шейдер преломления, SDF-нормаль, дисперсия,
  specular. Источник шейдера — Kotlin-строка, не `res/raw`: `BackdropEffectScope` не имеет `Context`.
- `GlassLevels.kt` — таблицы уровней и целей (`GlassTarget`: `BAR`, `PANEL`, `CARD`, `BUTTON`,
  `CONTROL`, `LIST_ITEM`). `CONTROL` — кнопки, переключатели, чипы, строки меню: уровень до 2 и
  paint всегда `TINT`, сэмпширующего слота у него нет структурно. Это осознанно, не заглушка:
  контролов на экране десятки, квота кадра уходит карточкам. На контролах стекло = тинт + кромка +
  specular, и в KDoc так и написано — не называть это преломлением.
- `SceneBackdrop.kt` — **два** снапшота: `chrome` (панели) и `page` (фон под контентом).
- `GlassLitEffect.kt`, `GlassSurface.kt` — lit-эффект для поверхностей без снапшота и обёртка.

AGSL требует API 33+ (`glassSupportsRuntimeShader`), ниже — деградация. Бюджет слоёв —
`glassSamplingLayerBudget(scope)` (`GlassLevels.kt`, применяется в `Theme.kt`); новый слой стекла
без бюджета = просадка кадров.

**Две грабли, на которых уже наступали:**

1. **Тело стекла нельзя рисовать внутри `drawBackdrop` / `onDrawSurface`.** Там `size` — это
   пространство записи бэкдропа, а не размер элемента: `Path` получается растянутым на весь холст,
   и по экрану идут линии и дуги. Тело рисуется слоем на самом узле (`Modifier.glassBodyLayer`,
   `drawWithCache`), а клип двойной — по габаритам узла и по `shape.createOutline`.
2. **Кромку рисуем дугами скруглений, а не обводкой периметра.** `drawPath(path, Stroke)` даёт
   рамку по всем четырём сторонам — в референсе её нет и выглядит это как обводка контейнера.
   На сэмплирующих поверхностях контур вообще рисует только шейдер (`borderAlpha = 0` при
   `shaderOptics`), иначе кольцо двоится.

## Настройки внешнего вида

- `data/datastore/AppearanceSetting.kt` — все поля, диапазоны, `normalized()`, `withProfileOf()`.
- `ui/pages/setting/SettingPreferencesUIPage.kt` — экран «Оформление», слайдеры и предпросмотр.
- `ui/modifier/Feedback.kt` — виброотклик: `VibratorManager` первым, `Vibrator` вторым, `HapticsEngine`
  (`VibratorManager` / `Vibrator` / нет) и строки диагностики для настроек. `performHapticFeedback`
  остался вторичным путём: это канал системных откликов касания, MIUI/OneUI/ColorOS фильтруют его
  для сторонних приложений и молчат без ошибки — не возвращать его основным.

Правила, которые легко нарушить:

- язык не владеет значениями, он их только интерпретирует; `normalized()` не должен смотреть на
  `designLanguage`, иначе переключение туда-обратно теряет данные;
- `withProfileOf()` вызывается только из UI при смене языка, никогда из чтения с диска;
- всё новое поле — с дефолтом, равным поведению до изменения, и с сантизацией от NaN/битого JSON.

## Мастер первого запуска

`ui/pages/onboarding/`: `OnboardingScreen` (шаги `Welcome → Language → Appearance → Providers →
Check → Done`), `RikkaMascot` (маскот на Canvas), `OnboardingChecks` (проверки), `OnboardingEntry`
(вход из настроек), `OnboardingStore` (прогресс).

Маскот используется и вне мастера — `MascotState` (`Idle`, `Thinking`, `Pointing`, `Happy`, …)
меняется по ситуации. Пустое состояние провайдеров (`ProviderEmptyState` в `SettingProviderPage.kt`)
говорит той же фразой, что шаг мастера: одно состояние — одна реплика, где бы человек её ни увидел.

## Понятия

- **Assistant** (`data/model/Assistant.kt`) — конфигурация: промпты, параметры, инструменты,
  память, regex, инъекции. Своя изолированная переписка.
- **Conversation** (`data/model/Conversation.kt`) — дерево `MessageNode`, метаданные и снимок
  `ConversationConfig`. После сохранения настройки читаются через `Settings.getAssistantOf()` /
  `getChatModelOf()`, а меняются через `ChatService` (`session.update {}` → `flush()`), не записью
  целого `Conversation`. Удаление — тоже через `ChatService`, иначе идущая генерация вернёт его
  обратно.
- **UIMessage** (`ai/src/main/java/me/rerere/ai/ui/Message.kt`) — платформенное сообщение:
  текстовые, графические, reasoning и tool-части, слияние стрим-чанков.
- **Message Transformer** (`data/ai/transformers/`) — конвейер до отправки и после ответа:
  Pebble-шаблоны, `<think>`, regex, документы как промпт, base64 → файл, OCR.

## Сборка и тесты

Нужны JDK 21 и Android SDK 37; `bun` и `pnpm` в `PATH`, потому что `:web` собирает `web-ui/`.
Сабмодули `material-color-utilities` и `llama.cpp` — `git clone --recursive`. `google-services.json`
не нужен.

```bash
./gradlew assembleGithubDebug     # debug GitHub-канала
./gradlew assembleGithubRelease   # release, arm64, из него CI делает APK
./gradlew bundlePlayRelease       # AAB для Google Play
./gradlew assembleRelease         # release текущего канала (этим собирает CI)
./gradlew test                    # JVM-юнит-тесты всех модулей
./gradlew lint                    # Android Lint
```

Flavor `distribution`: `github` (по умолчанию) и `play`, один и тот же `applicationId`. Различия —
через `BuildConfig.IS_PLAY_STORE`.

Spotless объявлен в каталоге версий, но **не подключён**: `spotlessApply` / `spotlessCheck` не
существуют. Стиль держим руками, по окружающему коду.

## Локализация

- Строки — `app/src/main/res/values*/strings.xml`; у модулей (`search`, `ui`) свои.
- В Compose — `stringResource(R.string.key)`, ключи с префиксом страницы (`setting_page_`).
- Дубли строк роняют AAPT2 — после мержа всегда проверять `values-ru`, `values-ja`, `values-ko`,
  `values-zh*`.
- `plurals` обязательны для русского: формы `one/few/many/other`.
- Инструмент — `tools/i18n` (Bun).

## Конфликтные зоны

Файлы, которые мерж upstream чаще всего ломает; правки здесь — маленькими кусками и с проверкой
компиляции:

- `app/build.gradle.kts`, `gradle/libs.versions.toml`, `build-logic/` — версии, flavor, подпись;
- `app/src/main/java/me/rerere/rikkahub/service/ChatService.kt`, `ui/pages/chat/ChatVM.kt` —
  сигнатуры форка (наборы беседы, notices, бюджеты);
- `data/model/Settings.kt`, `data/datastore/*` — сериализация: новое поле только с дефолтом;
- `ui/theme/*`, `ui/pages/setting/SettingPreferencesUIPage.kt` — здесь сходятся язык, стекло и
  upstream-тема;
- `app/src/main/res/values*/strings.xml` — дубли строк после любого мержа;
- `.github/workflows/` — сборка и релиз, трогать только осознанно.

## Соглашения

- Язык кода — английский; комментарии — по-русски, только про неочевидное (почему, а не что).
- Не выдумывать API: сначала `grep` по модулю, потом сигнатура.
- Одна ответственность на файл; состояние — через `ChatService`/`ConversationSession`, не снимком
  `Conversation`.
- Ошибки — значениями, не исключениями наружу.
- Никаких «временных» обходов в UI-теме: они остаются навсегда и ломают следующий мерж.
