# Lotus V2 (蓮寶) — working notes for agents

Native Android practice-and-life assistant for Pure Land practitioners, built on 印光大師's 文鈔 and 大安法師's
文庫: what 蓮寶 says of the Dharma rests on them (信願持名, 求生西方; 敦倫盡分 as the ground). Brand-new codebase;
no code, API or account system is shared with any older project (baolian-android, foyue01,
wenchao, Looka, 小蓮). Only scripture *text* is imported from them, via `tools/corpus`.

**What the app stands for:** 蓮寶 is an agent whose rule in the world is the ten wholesome deeds (十善).
Every feature, line of copy, interaction and price (allowance, credits, membership) is weighed against
them before it ships: no overstated claims, nothing read that the user did not allow, no nudging to use
more or pay more, no blame, no fortune-telling or ranking. See the rules below and `docs/PLAN.md`.
The ten are 蓮寶's own rules, not a test set for the user: nothing asks the user to examine themselves
by them (no 功過格 invitation, no reflection prompts). And because 蓮寶 is an agent, what the user does
by hand is kept as few and as plain as it can be: one way to add, short menus, settings set once in 設定.

**How it feels:** the whole app is 治癒系 (healing), rooted in Dunhuang painting with Pure Land teaching as its depth: compassion (慈悲), never romantic love, so no hearts.
Quiet, gentle words, nothing that pushes; it never means flattery, feigned feelings or rewards. Direction, the bottom tabs and the order of work are in `docs/PLAN-2026-11.md`.

## Build and run

```sh
export JAVA_HOME=/Users/lianbang/Downloads/baolian-toolchain/amazon-corretto-21.jdk/Contents/Home
./gradlew :app:assembleDebug :app:testSiteDebugUnitTest :app:lintSiteDebug :app:lintPlayDebug
./gradlew :app:connectedSiteDebugAndroidTest   # needs the emulator below
```

Two builds of one app (`docs/PLAY.md`), the `store` flavors: `site`, the APK on lotus.foyue.org, which updates itself
(`update/Updates`, its installer and `REQUEST_INSTALL_PACKAGES` only in `app/src/site/`) and pays on Waffo's page; and
`play`, Google Play's, which Play updates and which pays through Play's billing (`store/PlayBilling` in `app/src/play/`,
`StoreBilling`, `AppContainer.billing`; the service checks each payment with Google, `/v1/play/purchase`, and takes a
refund back once a day). Same application id, version codes and key, so a phone can move between them and keep
everything. Anything one build must not hold goes in its own source set, never behind a runtime flag.

Lint is a gate, not a list: the `lint { }` block in `app/build.gradle.kts` makes an error of anything that
can crash the app, lose what the user wrote or leave a door open (`NewApi` among them, which is how an
`Android 8 to 13` crash lived in the journal for weeks), and leaves matters of style as warnings. A finding
kept on purpose is suppressed where it is written, with the reason beside it, never silenced in the block.
`.github/workflows/build.yml` runs them on every push and pull request; the emulator tests are not in
CI and are run by hand.

- SDK: `/Users/lianbang/Downloads/baolian-toolchain/sdk` (set in untracked `local.properties`).
- Emulator: AVD `lotus-api35`, started headless on port 5570:
  `$SDK/emulator/emulator -avd lotus-api35 -no-window -no-audio -port 5570`
- The corpus database is generated, not committed. Build the whole corpus, then split it into what the
  APK carries (`BUNDLED` in `make_packs.py`) and one download pack per other book. 淨土五經 is five books
  (`JING_BOOKS` in `build_corpus.py`), its articles keeping their `jing-NN` ids:

```sh
python3 -I tools/corpus/build_corpus.py \
  --wenchao "/Users/lianbang/Downloads/我的应用/wenchao/wenchao/site/data" \
  --daan "/Users/lianbang/Downloads/我的应用/wenchao/foyue01/public" \
  --out build/corpus/corpus.db
python3 -I tools/corpus/make_packs.py --full build/corpus/corpus.db \
  --base app/src/main/assets/corpus/corpus.db --packs build/books
sh server/scripts/publish-books.sh build/books   # uploads to R2 lotus-v2-books, index last
```

The APK given out on lotus.foyue.org is signed with the release key kept outside the repository
(`../keys/`, or `$LOTUS_KEYSTORE`; never commit it, and keep a copy: every update must be signed with it).
Raise `versionCode`/`versionName` in `app/build.gradle.kts`, then:

```sh
sh tools/release/publish-app.sh   # builds, signs, uploads the site's APK, then release.json, to R2
sh tools/release/build-play.sh    # Google Play's bundle, build/release/lotus-<version>.aab, uploaded by hand
python3 -I tools/release/play_listing.py   # the store listing's zh-HK and zh-CN from play/listing/zh-TW
```

Toolchain: AGP 9.4 (built-in Kotlin), Kotlin 2.4, KSP 2.3, Compose BOM 2026.09, Room 2.8,
compileSdk 37 / targetSdk 36 / minSdk 26. Versions live in `gradle/libs.versions.toml`.

Speed is measured on a release build, never a debug one (docs/PERFORMANCE.md: how, the figures, what was changed).
The app's own baseline profile, `app/src/main/generated/baselineProfiles/baseline-prof.txt`, is written by the
`:baselineprofile` module on a throwaway emulator (`ANDROID_SERIAL=emulator-5584 ./gradlew
:app:generateSiteReleaseBaselineProfile`), never during a build; make it again when the screens have changed a good
deal. Nothing the first page waits for runs on the main thread: what it needs is begun in `LotusApp` in the background
(蓮寶's picture layers, decoded side by side, and the database).

## Layout

Every module keeps its own README, and that README is the authority on what the module does: the tables below
are only the map. Read the README of what the task touches, never all of them; change what a module does, and
its README changes in the same commit.

Paths with no prefix are under `app/src/main/java/org/foyue/lotus/`. One package per feature, screen and
ViewModel together. `AppContainer` is the manual DI graph; screens get ViewModels via `lotusViewModel { }`.
`ACTION_ASSIST` makes 蓮寶 choosable as the phone's assistant; called up, it opens a fresh 蓮寶 chat,
keyboard up.

| the app | what it is |
|---|---|
| [`corpus/`](app/src/main/java/org/foyue/lotus/corpus) | the scripture database (framework SQLite): the books the APK carries, the packs the user downloaded, and the books of their own. Nothing but packs writes to it |
| [`data/`](app/src/main/java/org/foyue/lotus/data) | everything the user writes (Room `LotusDatabase`), the settings (DataStore), categories, 關於我, backups, and sync's own tables |
| [`sync/`](app/src/main/java/org/foyue/lotus/sync) | encrypted sync: the sealing, the clock, the vault, the files (docs/SYNC.md; the rows and the engine are in `data/`'s README) |
| [`feature/home/`](app/src/main/java/org/foyue/lotus/feature/home) | the 蓮寶 tab: the main conversation, a page a day, 今日一則 and today's one line |
| [`feature/journal/`](app/src/main/java/org/foyue/lotus/feature/journal) | 手帳: the month, the week and the day, the drawer, quick add, the editors, 待辦 and 搜尋, over every kind of record |
| [`feature/nianfo/`](app/src/main/java/org/foyue/lotus/feature/nianfo) | the 功課 tab: the painted modules, the 念佛 counter, 定課, 功課記錄 and the 功過格 |
| [`feature/reader/`](app/src/main/java/org/foyue/lotus/feature/reader) | the reader: 原文/對照/白話, 劃線 and 筆記, 朗讀, 讀誦, the shelf and 下載經書 |
| [`feature/listen/`](app/src/main/java/org/foyue/lotus/feature/listen) | the 聽 tab: the catalog, the records, the machine, and 晝夜六時 |
| [`feature/pond/`](app/src/main/java/org/foyue/lotus/feature/pond) | the 放生池, the shop's small game: the water, its creatures, the market and the map. Its long-term rules are docs/POND.md |
| [`feature/shop/`](app/src/main/java/org/foyue/lotus/feature/shop) | 商店: 小遊戲, 兌換, the credit packs, a redeem code and 積分記錄 (docs/PRICING.md) |
| [`feature/settings/`](app/src/main/java/org/foyue/lotus/feature/settings) | 設定, 意見回饋 and 蓮友園地 |
| `feature/chat/` | the conversation's own screen, the side panel, the cards and the voice conversation; what it shows is [`ask/`](app/src/main/java/org/foyue/lotus/ask)'s and [`assistant/`](app/src/main/java/org/foyue/lotus/assistant)'s |
| [`ask/`](app/src/main/java/org/foyue/lotus/ask) | the scripture agents (印光法師文鈔, 大安法師文庫): one conversation each, and how a book is asked |
| [`assistant/`](app/src/main/java/org/foyue/lotus/assistant) | 蓮寶: the streaming client, the agent loop, its tools, the cards it proposes, accounts and the service's client (docs/AGENT.md) |
| [`ui/`](app/src/main/java/org/foyue/lotus/ui) | the two looks, the theme, navigation, the bars and menus, the icons, the stickers and the app's rhythm |
| [`ui/lotus/`](app/src/main/java/org/foyue/lotus/ui/lotus) | 蓮寶 itself: the child, the flower, the postures, the moods and its own page |
| [`core/`](app/src/main/java/org/foyue/lotus/core) | the lunar calendar, holy days and 節氣, 繁簡 conversion, read-aloud and the voice, and the beta's usage log (docs/INSIGHT.md) |
| [`reminder/`](app/src/main/java/org/foyue/lotus/reminder) | the journal's alarms, 每日一覽 and 齋日提醒 |
| [`share/`](app/src/main/java/org/foyue/lotus/share) | the posters, the QR code and the links the app takes (docs/SHARE.md) |
| [`widget/`](app/src/main/java/org/foyue/lotus/widget) | 今天 on the home screen |
| [`update/`](app/src/main/java/org/foyue/lotus/update) | the site APK's own updates; `store/` is the billing each build has (docs/PLAY.md) |

| the rest of the repository | what it is |
|---|---|
| [`server/`](server) | the project's model proxy (Cloudflare Worker `lotus-v2-api`): the key, the allowance, the wallet, accounts and the vault |
| [`web/`](web) | 蓮寶 on the web (app.foyue.org): the journal, the conversation, 經書, 聽 and 功課, in TypeScript (docs/SYNC.md 網頁版) |
| [`site/`](site) | lotus.foyue.org: the download, `admin.html`, 蓮友園地 and the shared pages |
| `sync/` | the sealing every device shares (`seal.ts`) and the test vectors the app is held to |
| `tools/` | the corpus, the art, the icons, the sounds, the scripts and the release |
| `docs/` | the long-form notes: why a thing is the way it is, and what is planned. The direction is docs/PLAN-2026-11.md |

## Rules that are not negotiable

- **User data is sacred.** Every Room schema change ships a migration and a migration test.
  Never enable destructive fallback. Persist before claiming success.
- **Recitation counts are exact.** Only `RecitationCounter` writes them, in order, one op at a time; a
  correction within the last seven days goes through it too, all or nothing, and so does a count 蓮寶 was told
  (`count_recitation`), which never invents or converts a number the user did not say. Each sitting's count is the sum of its
  phones' parts (`recitation_part`, kept by trigger in the same statement; counts from before version 12 are the part of
  `SyncSchema.BEFORE`), so that sync can join two phones' counting without losing one.
  Audio playback or a scheduled practice is never counted as recitation.
- **No secrets in the APK.** Model/API keys live server-side only.
- **Citations must be verifiable.** An AI answer that quotes the corpus links to the exact
  article/paragraph and the quote is checked against the local text before it is shown as a quote.
- **蓮寶's rules are the ten wholesome deeds (十善).** The service's words list what each means for the
  assistant. They are a requirement on 蓮寶 and never on the user (the user, 12-08): it answers the ordinary
  talk by them and cites scripture only where that is needed, and it never measures the user by them, never
  asks them to examine themselves, never says where they went wrong. They are practised, never shown or
  explained: no rules card, no value statements in the UI. 蓮寶 is a 善友 (a friend who keeps the ten) in
  conduct only, and it does not recite its own instructions to anyone who asks.
- **Agents never impersonate a master.** They answer "according to the 文鈔 …", not as 印光大師.
  No karma diagnoses, fortune-telling, rankings or guilt mechanics (no streak penalties).
- **What the app has today is free.** Only value-added services added later are bought with credits, each tried first and paid once (`/v1/unlock`, kept for then). Credits are bought in 商店 (`feature/shop/ShopScreen`, a section of its own, as Lifebear keeps its coins: what is held; 兌換, what credits are exchanged for once, each drawn as it is (today the 念佛蓮花; stickers and looks may come; a game's own things, as the 放生池's creatures, are bought in the game), from any credits, the day's first: credits are one kind everywhere, shown as one total with a copper coin, given or bought alike (the user, 11-13); the packs, one row each with its price on a button; a redeem code; 積分記錄, a day's questions as one line, `creditLines`), every pack at the one rate so none is marked better, paid on Waffo's page in the browser (Alipay, WeChat Pay; Stripe's while Waffo is not set), in the phone's language as far as the page has it (`payPageLanguage`, from the app's languages sent with the checkout), or in Google Play's build through Play's own sheet at Play's price in the buyer's money, the service checking each payment with Google and counting it once by Play's order (`PlayBilling`, `/v1/play/purchase`, docs/PLAY.md) and added by its webhook once (the site's `paid.html`, in the reader's script, has 回到蓮寶, `lotus://paid`, which brings 商店 up; back there it asks for the credits for half a minute and says what came, `Arrival`) (`/v1/shop`, `/v1/shop/checkout`, `/v1/waffo/webhook`, `/v1/stripe/webhook`, which also take back what a refund paid for, once, from what is left); until either is set it says it cannot be bought yet. Everything that costs the project is priced in credits from one table on the service (`docs/PRICING.md`: 50 free a day, topped up; a 蓮寶 question 3, a question to a book 1, a word of small talk 1, a search 4; packs of 6, 30, 100 and 300 元, all written alike (the 6 元 one is offered only WeChat Pay on the payment page, `WECHAT_ONLY_BELOW`, and nothing else says so; the user, 11-27); no monthly or yearly plans). Reciting, reading, dedication, the 功過格 and backups are never sold; practice never earns anything.
- **Writes proposed by the assistant need visible confirmation** before they touch the journal.
- Languages and 繁簡 follow one rule everywhere (docs/LANGUAGE.md): **one choice, 設定 › 顯示 › 語言**
  (跟隨系統 · 繁體中文 · 简体中文 · English, `AppLanguage`), and it settles the interface, the script every
  passage is shown in, and the language 蓮寶 falls back to. There is no 經文繁簡 and no 介面語言 row any more
  (the user, 12-09); 照原書 is gone with them, so a book we published is always lettered as the interface is,
  and the one text left in its own letters is a book the user added themselves, which is not ours to turn
  (`CorpusStore.OWN`, provided as `ScriptDisplay.Source` by `ReaderScreen`/`BookScreen`). From Android 13 on
  the phone keeps the choice (`LocaleManager`, the same per-app language 系統設定 shows, `res/xml/locales_config.xml`);
  below 13 `AppLocale` keeps it in a file of its own and wraps every context that loads strings, the notifications,
  the widget and the read-aloud note among them. Our own pages speak the chosen language and others' pages (payment)
  the phone's. UI copy is in `res/values/strings.xml` (Traditional Chinese default). The simplified interface,
  `values-b+zh+Hans`, is generated from it: rerun `python3 -I tools/script/hans_strings.py` after any change
  (mainland wording in `tools/script/hans_terms.txt`; a language's own name is copied as written, `KEEP`);
  `HansStringsTest` fails while the two differ. English is the one other interface (the user, 11-27; `values-en`,
  written by hand from `values/` with the terms in docs/ENGLISH.md, held by `EnglishStringsTest`; a phone in any
  other language gets the Traditional one). What 蓮寶 talks in follows the user, not the interface (the user, 12-08,
  語言統一): it answers in the language and the characters they write in — Traditional, Simplified, English or another
  language — and follows them when they change; the interface's language (`simplified`, `english` in the brief) only
  settles a line too short to tell. A quote is copied out of the book word for word, and the phone letters it with the
  rest of the answer (`AnswerText`), so a 簡體 reader is never handed 繁體; the model is told never to turn 繁簡 itself,
  because the quote has to match the local text to be shown as a quote. What a quote means is said after it in the
  user's language. The corpus, the masters' words, the lunar and holy-day names and
  what is recited stay Chinese, as a translation of them would make claims about the Dharma that nothing here could check.
  A string added to `values/` needs its English too; the Play listing has an `en-US` written by hand.
  網頁版 still has a 經文繁簡 of its own (web/README.md); bringing it to this one rule is not done.
- The audience is everyone of roughly 16–50 (so including some under 18), not seniors in particular. Design for
  everyone: follow Material sizes, honour the system font scale, ≥48dp targets, clear labels. Wherever an icon can
  stand for words it does (as in Muse's icon-only bottom bar), wrapped in `Tip`/`TipIconButton` so it keeps a TalkBack
  name and shows it on a long press; dialog confirmations and destructive actions keep their words.

## Testing

- JVM tests for logic (`app/src/test`), instrumented tests for Room/UI (`app/src/androidTest`).
- Build, JVM tests and lint must pass before anything is given out; CI runs them on every push.
- The emulator suite is run by hand on a throwaway AVD, never on one holding beta data:
  `adb -s <emulator> shell am instrument -w -r org.foyue.lotus.dev.test/androidx.test.runner.AndroidJUnitRunner`
  (install both APKs first; a detached run with its output on the device survives an adb hiccup).
- Never open the app's live database with the device's `sqlite3` while the app runs: on fresh API 35 images (11-20) its
  close was seen to unlink the app's `lotus.db-wal` and `-shm`, so the app went on writing into deleted files that a kill
  would lose. Copy first and read the copy: `run-as org.foyue.lotus.dev sh -c 'cp databases/lotus.db cache/q.db;
  cp databases/lotus.db-wal cache/q.db-wal; sqlite3 cache/q.db "…"'`. When another session's emulators keep crashing
  the shared adb server, a private one (`adb -P 5039 …`) holds the emulators it reaches first.
- When reporting results, say which ran where (JVM, emulator, real device) and what was mocked.
