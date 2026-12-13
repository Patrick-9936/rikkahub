# RikkaHub Agent

**Your phone, automated.** A fork of [RikkaHub](https://github.com/rikkahub/rikkahub) that turns the
Android LLM chat client into a real on-device agent: device control, scheduled jobs, an in-app
browser the model drives, a Linux workspace, SSH, screen automation, local models, and a Telegram
bridge. Everything is opt-in.

[![Release](https://img.shields.io/github/v/release/Patrick-9936/rikkahub?include_prereleases&style=flat-square&label=release)](https://github.com/Patrick-9936/rikkahub/releases)
[![Android 8+](https://img.shields.io/badge/platform-Android%208%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/Patrick-9936/rikkahub/releases)

---

## What is this

Upstream RikkaHub is a chat client: it talks to an LLM and renders the answer. This fork keeps all of
that and adds a real execution layer on top — the model can act on the device, not just describe it.

The agent layer is built and maintained separately from the upstream sync. Upstream provides the chat
client, provider abstraction and UI; the agent overlay provides tools, scheduling, automation,
sandboxing and remote control.

> This fork is not affiliated with the upstream RikkaHub maintainers. Bugs in the agent layer belong
> here; bugs in the chat client itself belong to [upstream](https://github.com/rikkahub/rikkahub).

---

## Features

### Device control

Tap, swipe, scroll, type, take screenshots, open apps, adjust brightness and volume, post
notifications, read battery, Wi-Fi, signal, location and sensors, read contacts and SMS, send SMS, set
wallpaper, read and write NFC tags, sign and encrypt with the Android Keystore, access external
storage and SD cards, and manage ZIP archives. **80+ tools**, all of them off by default.

### Phone Use

Two ways to drive the screen. Shizuku and Termux give the model a shell; **Phone Use** gives it eyes
and a finger through an accessibility service: screenshot, tap, swipe, type, press keys, open apps —
with a floating window so you can watch what it is doing and stop it mid-step. Android 11+, GitHub
builds only (the Play build has no accessibility service).

### Shizuku

Install [Shizuku](https://github.com/RikkaApps/Shizuku/releases/latest) and the assistant can run
shell commands with more privilege than a normal app — no root, no Termux. Useful for granting
permissions, poking system settings and inspecting packages.

### Workflows and schedules

Describe a trigger and an action in plain language: *"when I get home, turn the ringer off."*
**19 triggers** (Wi-Fi, Bluetooth, headphones, geofence, app launch, notification, time, charging,
screen state) and **14 conditions** (battery thresholds, sunrise/sunset, day of week, foreground app)
decide when it fires. Schedules run on any cadence — cron or `@every Ns` — survive reboots, and can
either think at runtime or replay a fixed action with no tokens spent.

### Telegram bridge

Send a question, photo, PDF or voice note from anywhere. Approvals arrive as Yes/No buttons, and when
the model needs input it posts a tappable multiple-choice question. Where Telegram is blocked, point
the bot at a SOCKS5 or HTTP proxy.

### In-app browser

A real browser inside the app. The model clicks through cookie banners, fills search boxes, scrolls
and reads pages back to you, with a live action trail and a Stop button. Screenshots stream to the
chat after every step.

### Workspace

A Linux environment on the phone: shell, files, background processes, a file manager with editor and
previews, and copy in/out through the system picker. Long-running work survives across turns —
start a dev server, poll its output, kill it.

### SSH

Saved hosts, command execution, file transfer, backups, log tailing, and long-running remote
processes that return a PID instead of hanging the turn.

### Local models

- **LiteRT** — download a model and run it on-device, GPU accelerated where supported.
- **llama.cpp** — GGUF models through a JNI build.
- **AICore** — Gemini Nano on Pixel 8/9/10+.

### And the rest

Sub-agents with their own context and model, context compaction that survives long runs, file-based
memory with consolidation, skills as Markdown playbooks, MCP servers, a built-in Doctor that audits
permissions and services and can repair them, media playback, and 19 search engines with a keyless
fallback.

---

## Safety model

Three layers, and they stack:

1. **Every tool starts off.** Until you enable a group for an assistant, the tool does not exist for
   the model.
2. **Per-call approval.** Changing operations ask first. Grants are scoped to a chat or an assistant.
3. **HARDLINE.** A command filter that no approval and no allow-list can bypass: `rm -rf /`, `mkfs`,
   `dd` onto a block device, fork bombs, `shutdown`/`reboot`, `eval $(...)`, `base64 | sh` and
   friends are refused before the approval prompt is even shown.

Web fetches are refused at DNS resolution if they point at a private network, credentials never reach
log files, cloud backups skip saved keys, and the Telegram bot answers nobody outside its allow-list.

---

## Download

**[Download the latest APK](https://github.com/Patrick-9936/rikkahub/releases/latest)** — signed with the
same key on every build, so updates install over each other.

- `rikkahub-agent-<version>-arm64-v8a.apk` — для телефона (почти всем нужен этот)
- `rikkahub-agent-<version>-universal.apk` — arm64 + x86_64, для эмуляторов и старых устройств

Package id is `excp.rikkahub`, so it installs alongside upstream RikkaHub. Android 8.0+ (API 26).

---

## Building

Requirements: JDK 21, Android SDK, [bun](https://bun.sh) and [pnpm](https://pnpm.io) on `PATH`. The
`material-color-utilities` and `llama.cpp` submodules must be initialised.

```bash
git clone --recursive https://github.com/Patrick-9936/rikkahub.git
cd rikkahub
./gradlew assembleRelease
```

`local.properties` may contain the signing config (`storeFile`, `storePassword`, `keyAlias`,
`keyPassword`); without it the release build is produced unsigned. Unlike upstream, this fork does not
need `google-services.json` — Firebase and Crashlytics were removed to keep the build free of Google
account plumbing.

Every push to a branch runs the **Build APK** workflow, which compiles and uploads a release artifact.

---

## Sync with upstream

The fork tracks upstream through staged merges over release tags, not one big jump:

```
2.5.1 → 2.5.2 → 2.5.6 → 3.0.0 → 3.1.2 → 3.2.0 → 3.3.4
```

Each step is resolved file by file and compiled in CI before the next one. Upstream is the source of
bug fixes and platform work; the fork is the source of agent features. Neither side is dropped.

Why staged: a direct merge across the whole range produces hundreds of conflicting files at once,
which is not reviewable and not verifiable. Smaller steps keep every conflict semantic rather than
mechanical.

---

## Author

Fork maintained by **[@Patrick-9936](https://github.com/Patrick-9936)** — agent layer, upstream sync and
release builds.

## License

GNU AGPL-3.0, inherited from upstream. See [LICENSE](LICENSE).

## Credits

| Project | Role |
|---|---|
| [RikkaHub](https://github.com/rikkahub/rikkahub) | The upstream chat client this fork builds on |
| [cron-utils](https://github.com/jmrozanec/cron-utils) | Cron parsing for the scheduler |
| [whisper.cpp](https://github.com/ggerganov/whisper.cpp) | On-device speech-to-text |
| [Termux](https://github.com/termux/termux-app) | Shell and package manager |
| [JSch](https://github.com/mwiede/jsch) | SSH client |
| [llama.cpp](https://github.com/ggml-org/llama.cpp) | Local GGUF inference |
| [quickjs-kt](https://github.com/dokar3/quickjs-kt) | JavaScript engine for skills and search scripts |
