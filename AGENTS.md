# TinyModels — agent instructions

## Superpowers

Start TinyModels work with the installed `using-superpowers` skill and select
the skills that fit the task. Use `brainstorming` and `writing-plans` for
feature design, `systematic-debugging` for defects, `test-driven-development`
for behavior changes, and `verification-before-completion` before reporting
results. Follow the repository's test commands and device-testing rules below.

## Development workflow: Test-Driven Development is mandatory

**NO PRODUCTION CODE WITHOUT A FAILING TEST FIRST.**

Every feature, bug fix, refactor, or behavior change follows Red → Green → Refactor:

1. **RED** — write one minimal test for the behavior, run it, and watch it fail for the
   right reason (missing behavior, not a typo or compile error).
2. **GREEN** — write the simplest code that makes it pass. Nothing more.
3. **REFACTOR** — clean up while staying green.

Rules:
- Tests written *after* the code do not count. Delete the code and start from the test.
- Verify the failure. If the test passes immediately, it is testing existing behavior.
- Run the full suite before claiming done, not just the new test.
- Applies to UI code too: extract the logic (clamping, stepping, commit-on-release,
  state transitions) into a testable unit and test that, rather than testing Compose
  rendering.
- Exceptions (throwaway prototypes, generated code, pure config) require asking the
  user first.

## Commands

```bash
# Compile
./gradlew :app:compileDebugKotlin

# Unit tests — all of them, before calling anything done
./gradlew :app:testDebugUnitTest -Pandroid.experimental.disableJdkImageTransform=true

# Single test class
./gradlew :app:testDebugUnitTest --tests "com.ai.tinymodels.feature.settings.SettingsViewModelTest" \
  -Pandroid.experimental.disableJdkImageTransform=true

# Debug APK
./gradlew :app:assembleDebug -Pandroid.experimental.disableJdkImageTransform=true
```

`-Pandroid.experimental.disableJdkImageTransform=true` is required locally: the Gradle
Java 25 toolchain resolves to a VS Code JRE that has no `jlink`, which breaks
`compileDebugJavaWithJavac`. It is an environment workaround, not a project setting.

## Before every push: mirror CI locally

GitHub CI (`.github/workflows/ci.yml`) runs three checks. **Never push until all
three pass locally.** A red CI run is a broken push, not a follow-up task.

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug \
  -Pandroid.experimental.disableJdkImageTransform=true
```

- `:app:assembleDebug` — compiles the app exactly like CI's first step.
- `:app:testDebugUnitTest` — the full JVM suite, not just the new test.
- `:app:lintDebug` — lint. It fails on **errors**, not warnings, so warnings may
  stay; any `Error:` line is a blocker.

If CI fails, reproduce it with the command above before pushing again. Do not
"fix forward" with an untested follow-up commit.

### Lint rules that break CI most often

- **`MissingTranslation` (error).** Every `translatable="true"` string in
  `app/src/main/res/values/` must exist in **all seven** locales: `values-de`,
  `values-es`, `values-fr`, `values-hi`, `values-ja`, `values-ru`, `values-ta`.
  Adding a string means adding all seven translations in the same commit.
- **`ExtraTranslation` (error).** Never add a locale-only key; it must exist in
  `values/` first.
- **`StringFormatInvalid` / `StringFormatMatches` (error).** Keep the same
  placeholders in every locale (`%1$s` stays `%1$s`, `%2$s` stays `%2$s`).
- Brand names, font names, format-only strings, and language endonyms should be
  `translatable="false"` rather than translated.

## Layout

- `app/src/main/java/com/ai/tinymodels/` — code, feature-first
  (`feature/<name>/`, `core/`, `data/`, `domain/`).
- `app/src/test/java/` — JVM unit tests. Put new logic tests here.
- `app/src/androidTest/java/` — instrumentation tests (device required).
- `llama-engine/` — our own GGUF engine for text and photos: official llama.cpp (pinned submodule) plus
  `engine.cpp` (all logic, no Android), `projector.cpp` (8-bit photo reader) and `jni.cpp` (thin bridge). Test it on the computer
  with `tools/test-llama-engine.sh`; write the failing C++ test there first. The app side is
  `LlamaRuntime`; `GgufEngineSelector` uses the older `gguf_lib` only as a backup.
  To support newer models, move the submodule to a newer llama.cpp tag and rerun that script.
- `docs/` — the GitHub Pages site. Plain static HTML/CSS, no build step.

## Codebase search: use graphify before grepping

A knowledge graph of the code lives in `graphify-out/` (~2.1k nodes, ~5.9k edges,
~109 communities). It is gitignored — rebuild it, never commit it.

```bash
# Ask a question about the code; returns only the relevant subgraph
graphify query "how does a chat title flow from the UI to the database?"

# Shortest relationship between two symbols or modules
graphify path "ChatTabScreen()" "ChatEntity" --undirected

# What a symbol imports, calls, or is used by
graphify explain "ChatListViewModel.kt"

# Architectural hubs
graphify god-nodes
```

Rules:
- Reach for `query` / `path` / `explain` **first** for structure, data-flow, and
  "what calls what" questions. Fall back to `grep` and `read` for exact literals,
  string resources, and anything the graph does not cover.
- The graph is **code-only** (`--code-only`): Kotlin sources are indexed; `docs/`,
  images, and XML are not. Use `grep` for those.
- `path` searches directed edges by default and often finds nothing useful; pass
  `--undirected` unless you specifically want call direction.
- `query` exits `3` when a name is ambiguous (candidates are listed) and `4` when
  nothing matches.
- A fresh clone has **no graph**; build it once — free, AST-only, no API key:
  ```bash
  graphify extract . --code-only --force && graphify cluster-only . --no-label
  ```
- Keep it fresh after code changes with `graphify update .` (cheaper, incremental),
  or the two commands above for a full rebuild. Check staleness against the commit
  in `graphify-out/GRAPH_REPORT.md` ("Graph Freshness").

## Device testing

**Never install, launch, or interact with the app on an emulator or a physical
device unless the user explicitly asks for it in the current session.** No
`adb install`, no `adb shell am start`, no UI automation, no screenshots from a
device, no logcat-driven verification. Compile (`:app:compileDebugKotlin`),
`assembleDebug`, and unit tests are fine. When a change needs on-device
verification, say so and wait to be asked.

## Conventions

- Settings flow: `SettingsViewModel` → `SettingsRepository` → DataStore → `AppSettings`.
  The app theme is driven by `settings` collected in `MainActivity`.
- Never write high-frequency UI state (slider drags, text input) to DataStore. Keep it
  local and commit on release.
- **Always release a model when the user leaves the screen that loaded it.** No text or
  image model may stay in RAM with no owner (it drains battery and blocks other models).
  The chat room (`ChatViewModel.onCleared` → `ModelManager.unloadInBackground`) is the
  reference. Games and benchmarks hold the model through `retainTextWork` /
  `retainBenchmarkWork`, and `ModelManager` unloads it when that lifetime ends unless a
  chat, the App Server or an image job still uses it. Image generation loads and closes
  its model inside each render. Any new screen that loads a model must do the same and
  have a test for the release.
- Do not bump `versionCode` / `versionName` unless asked.
- GGUF support and the additional languages are not implemented — the website must keep
  labelling them as upcoming.
- Do not commit signing material (`Release.jks`, `release.properties`), `.opencode/`,
  research notes, or generated assets. They are in `.gitignore`; keep it that way.
