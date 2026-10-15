# Lotus V2 (寶蓮) — working notes for agents

Native Android practice-and-life assistant for Pure Land practitioners. Brand-new codebase;
no code, API or account system is shared with any older project (baolian-android, foyue01,
wenchao, Looka, 小蓮). Only scripture *text* is imported from them, via `tools/corpus`.

## Build and run

```sh
export JAVA_HOME=/Users/lianbang/Downloads/baolian-toolchain/amazon-corretto-21.jdk/Contents/Home
./gradlew :app:assembleDebug :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest   # needs the emulator below
```

- SDK: `/Users/lianbang/Downloads/baolian-toolchain/sdk` (set in untracked `local.properties`).
- Emulator: AVD `lotus-api35`, started headless on port 5570:
  `$SDK/emulator/emulator -avd lotus-api35 -no-window -no-audio -port 5570`
- The corpus database is generated, not committed. Build it before the first app build:

```sh
python3 -I tools/corpus/build_corpus.py \
  --wenchao "/Users/lianbang/Downloads/我的应用/wenchao/wenchao/site/data" \
  --daan /Users/lianbang/Downloads/foyue/foyue01/public \
  --out app/src/main/assets/corpus/corpus.db
```

Toolchain: AGP 9.4 (built-in Kotlin), Kotlin 2.4, KSP 2.3, Compose BOM 2026.09, Room 2.8,
compileSdk 37 / targetSdk 36 / minSdk 26. Versions live in `gradle/libs.versions.toml`.

## Layout

- `corpus/` read-only scripture DB (framework SQLite). Original text, existing vernacular
  and anything AI-generated are always kept apart; AI output never enters this DB.
- `data/` the user's own data (Room `LotusDatabase`) and settings (DataStore).
- `feature/<name>/` one package per feature: screen + ViewModel together.
- `ui/` theme, navigation (`Navigator`: per-tab back stacks, entries own ViewModelStores), shared components.
- `AppContainer` is the manual DI graph; screens get ViewModels via `lotusViewModel { }`.

## Rules that are not negotiable

- **User data is sacred.** Every Room schema change ships a migration and a migration test.
  Never enable destructive fallback. Persist before claiming success.
- **Recitation counts are exact.** Only `RecitationCounter` writes them, in order, one op at a time.
  Audio playback or a scheduled practice is never counted as recitation.
- **No secrets in the APK.** Model/API keys live server-side only.
- **Citations must be verifiable.** An AI answer that quotes the corpus links to the exact
  article/paragraph and the quote is checked against the local text before it is shown as a quote.
- **Agents never impersonate a master.** They answer "according to the 文鈔 …", not as 印光大師.
  No karma diagnoses, fortune-telling, rankings or guilt mechanics (no streak penalties).
- **Writes proposed by the assistant need visible confirmation** before they touch the journal.
- UI copy is in `res/values/strings.xml` (Traditional Chinese default). Scripture text keeps
  its source script; display-time conversion is a separate concern.
- Older readers are a primary audience: large default type, ≥48dp targets, clear labels.

## Testing

- JVM tests for logic (`app/src/test`), instrumented tests for Room/UI (`app/src/androidTest`).
- When reporting results, say which ran where (JVM, emulator, real device) and what was mocked.
