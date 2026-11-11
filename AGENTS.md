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
./gradlew :app:assembleDebug :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest   # needs the emulator below
```

- SDK: `/Users/lianbang/Downloads/baolian-toolchain/sdk` (set in untracked `local.properties`).
- Emulator: AVD `lotus-api35`, started headless on port 5570:
  `$SDK/emulator/emulator -avd lotus-api35 -no-window -no-audio -port 5570`
- The corpus database is generated, not committed. Build the whole corpus, then split it into what the
  APK carries (`BUNDLED` in `make_packs.py`) and one download pack per other book:

```sh
python3 -I tools/corpus/build_corpus.py \
  --wenchao "/Users/lianbang/Downloads/我的应用/wenchao/wenchao/site/data" \
  --daan /Users/lianbang/Downloads/foyue/foyue01/public \
  --out build/corpus/corpus.db
python3 -I tools/corpus/make_packs.py --full build/corpus/corpus.db \
  --base app/src/main/assets/corpus/corpus.db --packs build/books
sh server/scripts/publish-books.sh build/books   # uploads to R2 lotus-v2-books, index last
```

The APK given out on lotus.foyue.org is signed with the release key kept outside the repository
(`../keys/`, or `$LOTUS_KEYSTORE`; never commit it, and keep a copy: every update must be signed with it).
Raise `versionCode`/`versionName` in `app/build.gradle.kts`, then:

```sh
sh tools/release/publish-app.sh   # builds, signs, uploads the APK, then release.json, to R2
```

Toolchain: AGP 9.4 (built-in Kotlin), Kotlin 2.4, KSP 2.3, Compose BOM 2026.09, Room 2.8,
compileSdk 37 / targetSdk 36 / minSdk 26. Versions live in `gradle/libs.versions.toml`.

## Layout

- `corpus/` scripture DB (framework SQLite): the APK's books plus the packs the user downloaded
  (`BookPacks`: index and packs from `server/`, checked by size and SHA-256, merged by `CorpusStore.addPack`
  and merged again after every app update). Nothing but packs writes to it. A book the user adds from a .txt or
  .epub of their own (`OwnBookParser`) is made into a pack on the phone, in the `mine` collection (我的書); it leaves
  the phone only in the backup file the user exports, is never deleted when a schema change stops it merging, and the assistant's search leaves it out. Original text, existing vernacular
  and anything AI-generated are always kept apart; AI output never enters this DB.
- `data/` the user's own data (Room `LotusDatabase`) and settings (DataStore). Everything the user
  writes is a `Record` (type + date/time + content + tags + category + passage link, `aiReadable` per
  record; an event may have an `endTime` on its day, or an `endDate` that makes it a stretch of whole days with no hour,
  repeat or reminder; a to-do may be `undated`, on no day, only in 待辦, its `date` the day it was written; a repeating
  item's skipped days are `RecordSkip` rows); recitation counts are not records and stay in `RecitationSession`. A `Category` is the
  user's own colour (修行 and 生活 seeded; any other the user makes; earlier unused defaults tidied once); removing one
  leaves its records uncategorized. `Backups` writes all of it (database + settings + the books of the user's own + the files attached in conversations, never keys) to one zip, keeps a
  daily snapshot on the phone (no books or attached files: they are on the phone already, a restore never takes one away or writes over one, and the attached files a kept snapshot names are not cleared away, `attachmentsKept`) and one before every restore; a restore is staged and moved into place at the next start (`StagedRestore`: copied and checked beside the data, a mark, then renames; killed anywhere it finishes at the next start, failed it puts all back and is dropped), books merged in by building the corpus again. `Memory` rows are 關於我: short facts 蓮寶 keeps in mind (with each assistant request
  at most 20: the user's requests of 蓮寶 first, then those sharing words with the question, `MemoryRank`, 繁簡 alike). As in Kelivo, `MemoryOrganizer` keeps them in the background:
  every few questions it asks a small model once what the user's own words hold worth keeping (身份, 做事方式, 表達風格,
  用戶指令), adds it and rewrites its own entries when they change; never from tool results, diaries or quoted text. A weekly
  tidy-up merges and drops among 蓮寶's own entries (at most a fifth a pass). The user's own entries are never
  rewritten. Every change is logged (`MemoryChange`, kept 30 days); 關於我 shows 蓮寶's recent ones, each with 復原.
  設定 turns the background keeping off. When the user says 記住, `remember` still shows a card; 忘了 is `forget`, at once.
- `feature/<name>/` one package per feature: screen + ViewModel together. The 蓮寶 tab (`feature/home`) is the
  main conversation: `ChatScreen(main = true)` on the thread kept in `Settings.mainThread`, and each day is a new page: the page's own items
  (蓮寶, 今日一則, today's one line) stand above today's words, with every earlier day folded to one line above them (`TalkPages.kt`: its short date and the first thing the user said, on the phone; a tap opens it in place; the last seven days stand day by day and anything older gathers to one line a month, `timeChain`, which a tap opens to its days, so a year is about twenty lines; a talk still going on at midnight is not cut, and nothing is deleted or summarised). A book agent's one conversation folds the same way, its last day left open. Other threads are side chats. 今日一則 walks a hand-chosen list, `assets/daily/passages.txt` (each passage once before any comes again; delete a line and it is gone; the words are read from the book, and a line the book no longer holds gives way to the next). Today's line (`TodayLine`) holds only what is there, so no 0 聲 before the first recitation and nothing on an empty day; one thing opens where it lives, more unfold into rows. The empty page's first sentence follows today (holy day, fast day if 齋日提醒 is on, open to-dos, events), worked out on the phone. `feature/journal/Agenda`
  is the journal's by-date view over every kind of record (and its writes). A repeating item changed from a later day changes from that day on with no
  question (`Agenda.split`, done marks going with it; earlier days stay as they were; opened on its first day, all of it), and ↶ in the corner puts it back
  (`split` returns the way back). One occurrence cannot be changed alone, only skipped (刪除 › 只刪這一次, `DeleteScope.Only`), which is all the
  editor asks before a delete: anything else goes at once, and ↶, for a little while, puts it back as it was
  (`Agenda.delete` returns the way back). The ↶ comes and goes as a menu does (150 / 120 ms). Quick add's `QuickParse` also hears "提醒我", a stretch of hours (兩點到四點, an end time)
  or of days (10日到16日, a stretch), a to-do for no day (哪天, 有空, 不急; opened from 待辦 it starts so), and
  "提前一小時提醒我" (a Bell chip shows it); a diary keeps the day it was opened on, whatever days its words mention. What it heard is one grey line under the box (kind · day · time · reminder · category), and a tap opens that line into the chips. Words it could not place (a repeat, 初一十五, 隔週, 月底: `Guess.unsure`) bring a small 蓮寶 to the end of that line; a tap hands them as they stand to 蓮寶's main conversation and goes to the 蓮寶 tab, where the cards come; nothing is sent unless it is tapped. Its microphone is one button: a tap dictates into the box, a hold of 300 ms listens and letting go saves as the arrow would (`HoldToTalk`; drawn 72dp off, the words stay unsaved in the box). The journal follows Lifebear, its motion included: pages at their 200 ms, the drawer as a bottom sheet settles, everything else at once, with none of our own (no flight, ink or stamp). The sheet rises first and the keyboard follows once it has; one Back closes it (the keyboard going away is taken as that Back), its words kept. The keyboard's return saves the line and leaves the sheet up for the next, one grey line under the box saying what was kept, with ↶; the arrow saves and closes. A day held down in the month, or a date held in the week or day, opens the sheet on that day. A day or a time is picked with one tap (`Pickers.kt`: a small month in a sheet; the half hours in a list, 其他時間… for the clock), with no 確定. Stored first, a saved line is simply on its day, ↶ deletes it and reopens the sheet with its words, ✎ opens the editor, and nothing opens by itself unless the day's cell is out of sight. A row opens on a tap, where it is changed or deleted with a question first, as in Lifebear; no row answers sideways, and there is no swipe to delete. Nothing is held and carried: another day is chosen in the editor, or told to 蓮寶. A stretch is one bar through its days in the month and in the week's band, on the same line in each (`spanLanes`, `cellLines`), above a holy day's name so nothing breaks it, its title at its start and at each week's. The editor shows only what is set: an end (`EndChip`, beside the date or the time), repeat, reminder and category stand as rows once set, and until then as one strip of icons. The journal has three views (`JournalScreen`, `JournalView`, kept in `Settings.journalView`), chosen from the one menu that the year and month at the top open, or turned month › week › day › month by one calendar icon beside ＋ (`nextView`) (leaner than Lifebear, whose top right has a view icon: ours has only ＋ there), which also holds another month (選月份), 待辦 (`TodosScreen`: every to-do not done, the coming first, then those on no day, then the earlier latest first, with no counts or lateness; a tick stays a moment, ticked, then the row goes, with ↶; its ＋ adds one for no day; today's drawer no longer folds in earlier to-dos) and 搜尋 (今天 is a second tap on the tab): the month, one scrolling list settling on a row, and the week and the day (`Timeline`), seven columns or one over a band of what has no hour (`journal_all_day`) and 24 hours of 75dp with a 40dp ruler, turned sideways week by week or day by day, overlapping items side by side (`timelineBlocks`), each as long as it lasts; a week's band keeps one height, a day's fits what it holds (one row for nothing or one thing, two at most, the rest scrolling inside it), a to-do is ticked where it stands, a line marks now (`NowLine`), and they open two hours before now (not before 7), or higher, at the earliest item of the week or day shown (an early 早課; `hoursBefore`). A tap on an empty half hour adds there, the sheet opening with that time (`onHour`) and a pale hour-long block marking the place while it is up; a second tap on the tab also brings the hours back to now. A day's drawer holds what the user put down (no conversations, which live with 蓮寶); in the month, routines repeating daily show only in today's cell unless 設定 shows them everywhere, and the week and the day show them in their hours. A tap on a day opens its drawer in any view, and again, or Back, closes it; in the month its week comes to the top with the next under it. The drawer stops closed, half and full (over the whole month, the bar dimmed; a tap on the bar lets it back down), drawn by its head or by its list as a bottom sheet is, and a finger across it turns the day (`DaySheet`: one page composed at a time, the words of the days either side read ahead, `JournalViewModel.pages`), a week or day view behind it going along; stickers, which belong to the month's cells, go to the month first. Nothing is laid out on the way: the drawer has one height and moves as a layer, the month goes up as one (`sheet`, `shift`), the list holds one row more than shows so that the next week is there, and the month rests where the user left it if the week is among its rows (`WeekRows.restingRow`), so closing brings back the same place. A day opens only there (`Route.JournalDay` from links and reminders is turned into that by `LotusRoot`).
  The 功課 tab (`feature/nianfo/PracticeScreen`, still `Tab.Nianfo`) has two windows (`PracticeWindows.kt`: a still picture of what is being counted, and once it is turned on an empty bowl or still water for the 功過格; they only open, nothing counts there, and each page opens out of its window, `StageOrigin`), then any other 功課 in use, then 定課 (`isPractice`). The counter (`NianfoScreen`, `Route.Counter`) and the 功過格 share one layout (`PracticeStage.kt`): back and a name above, the rest in one menu (`StageBar`), the page itself the picture, and taking back shown only for a little while after something is done (`StageUndo`; the counter's menu always has it). Every finger on the counter counts on its own, so two thumbs in turn lose nothing (`PageTouch`, `countingPage`; Android taking a touch back is no tap). A finger drawn up 96dp ends the sitting, the picture rising with it, as do the words at its foot; drawn clearly up or across and let go short (past half of that) it does nothing; anything less is a tap, so that no count is lost. A 定課 row has no ⋮: a tap opens it, a long press offers to stop it after today. The counter opens full-screen, with no tab bar under it. A long press on the app's icon opens it (a dynamic shortcut, `MainActivity.publishShortcut`). A name is told on what the user picks (`CounterMode`: a string of 108 beads, a lotus that grows through each 108, or a wooden fish; a sutra or a bow keeps its plain ring), by a finger across the page or in its 設定. The 東林佛號 is started from the page's menu (標準 or 共修, whichever is picked is remembered); while it plays the foot has its volume and the way to stop it. Beads, fish and counting are free for good; the lotus is exchanged for credits once (`lotusOwned`, `shownMode`), tried first on the page as long as one likes (a finger across to it, or 設定, says 試用蓮花 with its price and 不用了; nothing kept), and kept by whoever chose it while it was free (`keepLotusGivenFree`); the service's unlocks bring it back on another phone of the account.: `CounterStage` is all that moves and follows only the number the database holds, so a failed write moves no bead, and a page opened, another 功課 or a far correction simply is; `CounterArt` paints the mode once in the 功過格's hand, `CounterCanvas` draws it, asking for no frame at rest however long the sitting. A tap's sound (`TapSound`: two beads, a drop or the fish; `res/raw/` made by `tools/sound/counter_sounds.py`) is off until its one slider in 設定 is raised (all the way down is off; letting go plays it) and silent on the quiet page; 震動 has its own switch. The wooden fish is a turned sphere whose carving follows it and must never read as a face. 設定 there says how many 聲 a tap counts (1, 10 or 108; a sutra or a bow is always one), and a moon turns the page black with no number (`QuietCounting`: taps and volume keys still count, a long press or Back returns, a failed write brings the page back; the system bars stay, as hiding them brings a notice that swallows taps). 撤銷 takes back the last thing done to the 功課 on the screen, never another's. A day's count can be set
  right for seven days (改數目, `RecitationCounter.correct`); a write that failed stays said until read (`failed`, `failureSeen`); 結束本座 opens the 回向偈 or 蓮池大師's 發願文
  (`Dedication.kt`), read word for word from the bundled 嘉言錄 and 600問, nothing kept or counted. 功過格 is the
  user's own, as 印光大師 asks (為己之學), kept with 大安法師's white and black beans: off unless turned on in 設定, its window on the 功課 tab
  opens today's bowl (`LedgerScreen`), where a 白豆 or 黑豆 is tapped or carried in, with a line if the user likes; neither that window nor the journal's day shows the day's beans or their words, only that a day has them (`Merit`
  / `Fault` records, never readable by 蓮寶, who never brings it up); a white bean offers the 回向偈, a black one 念佛 (the counter). Nothing totals
  beans across days in numbers, scores them or counts days in a row; a bean tapped in the bowl, or the list that opens from the page's name in its bar, can be given a line or taken back (撤銷, for a little while under the bowl). Today's bowl empties by itself: the first opening on a new day, the last day's beans go over its lip into the 琉璃甕 at the foot of the page, one see-through jar a month whether or not it is full, oldest at its foot (`LedgerJar.kt`: `ledgerView` works out where each record lies from `Settings.ledgerPouredAt` and `ledgerSeen`, no Room change; a jar shows one place to a bean until it is full, then a sample in order, and full means nothing). The jar opens over the bowl, one month at a time: a hold on a waiting bean pours that colour to its own side of the bowl (a look, in true proportion past 58 beans; records unchanged, all poured back on leaving), a tap on the jar picks one bean and says its day and line, a drag or a shake stirs it. Drawing the bowl down, from anywhere on it, or standing the phone up on its foot and holding it there (the bowl leans meanwhile; picking the phone up to read pours nothing, `LedgerStage.feel`) pours today's bowl early, and for a little while that can be taken back (`takeBackPour`). A tap anywhere else on the page, or a finger drawn along the jar, sends the jar back. On the water or an earlier day's bowl there is no jar. A petal comes down now and then (雨天曼陀羅華), rests and fades. An earlier day opens as a plain list in the order put down, an
  older bean's ten-deed marks and words as they were. Any earlier day, however long ago, can be added to in its own bowl (補記, from the calendar on that list; a bean so added says 補記, not an hour); no later day can. One line of the user's own vow may stand over the bowl (`Settings.ledgerVow`), with no number or progress, sent nowhere and never read by 蓮寶. The user switches freely between a bowl and a pond (`Vessel`, one icon beside the menu or a finger across the page, kept in `Settings`): in the bowl the beans lie and roll (`BeanPile`, plain fixed-step arithmetic, past 70 the oldest lie still beneath; they feel the phone's tilt through the accelerometer, only while the page is on screen), on the water one splashes and sinks out of sight, and turning back finds it lying with the others. `LedgerStage` is all that moves, both colours alike; `LedgerArt` paints it once to bitmaps, in code with a brush-width line, not from ChatGPT; `LedgerCanvas` draws it, and only drawing reads the frame. A waiting bean is tapped (a short slide still counts as a tap), carried, or thrown upward. A bean flies at once and is written at the same time; a failed write never lands, and nothing offers anything until the write is kept. Touch answers by haptics, and by a sound only if turned on (a bean on glaze, a drop on the water; both switches in the page's menu), as the page may be used in company. Beans are painted lying 24 ways, their shape and scar turned and the light kept where it is. Under "remove animations" everything arrives at once (a bean, a pouring, the jar) and the page says in words that a bean is down.
- `feature/reader/` the reader. A tap on the text hides or shows its bars; a double tap or long press selects a
  sentence (`Selector`, `Passage`), handles stretch it a character at a time, and a bar at the foot offers 劃線, 筆記,
  問, 朗讀, 複製, 分享. A 劃線 is a reading note with no words, its place (source offsets) in `Record.data`
  (`PassageMark`), found again by its words if the text is revised. 註釋 terms are marked in the text and open in a
  card. `ReadAloud` reads a whole article sentence by sentence, app-wide so it runs on into the next article with the
  screen off; never counted as recitation. A book's 劃線與筆記 open from its page and export as text.
  The shelf is a bookshelf: books stand face out on planks, by set, as many to a plank as the width and font scale allow
  (`ShelfRow`). A book is one drawn thread-bound cover (`BookCover`; `book_*.png`, one colour a set, made from one ChatGPT
  master by `tools/art/Books.java`), its title written down the slip by code (`slipColumns`), never in the picture, so any title
  is right. The shelf holds only the books on the phone; every other book waits on 下載經書 (`LibraryScreen`, icon
  `BookDownload`), one entry at the shelf's end, where the reader chooses what to take and can remove it again.
- `ask/` the scripture agents. Only 蓮寶 has a face; a book agent's face is its set's book from the shelf with its name on the slip (`BookCover`, `coverOf` its first collection), named after the book (印光法師文鈔, 大安法師文庫). They are listed in the side panel under 蓮寶, a row each with the name alone, as a list of bots, everyone in the same round 40dp place so the names line up (蓮寶 as a bust, a book standing whole in it, never cut to the circle) (`BookRow`; more than five fold behind 全部, `shownBooks`), and a book agent never calls for attention (no dots, no counts, no last words, no message first). It is one conversation (`ChatViewModel.finding`; the older threads stay among the side chats), opened from its row there, a book's page (問這部書), a passage (問這一段) or 今日一則, never switched to inside a chat. All the agents there are today are free to add; a question costs what a question costs. An answer lies on
  the page in the interface face, with no bubble (only the user's words have one); a quote in it is set as scripture
  (reading face, a rule, source line) only when `AnswerFormat.sourceOf` finds it in an exact citation; otherwise it reads
  as plain words. That the answer is AI's is said once, under the newest answer, with copy, 朗讀 and 存成筆記 there only; any earlier answer has them in its long-press menu. The composer's end is one button, as Muse's: the microphone while there is nothing to send or while it listens, the ink arrow once there is, the stop square while an answer is written.
  Answers are NotebookLM-like: the articles they rest on fold under 「依 N 篇原文」, and an answer with sources
  can be kept as a reading note linked to its first exact passage (存成筆記). 文鈔 is asked through the project's
  service (`/v1/ask/wenchao`, which holds the wenchao key), or with the user's own key; 大安 asks foyue.org directly.
  The registry: `AgentRegistry` is the one list of who answers (蓮寶, 文鈔, 大安, plus any the
  book index lists from `tools/corpus/agents.json`); the prompt, `ask_scripture`, the reader and the menus follow it.
  A thread stores the agent's id, so an id never changes (蓮寶's stays "baolian").
- `assistant/` 蓮寶: OpenAI-compatible streaming client with tool calling, the agent loop
  (`AssistantEngine`) and its tools (`RecordTools`). Reading tools see only `aiReadable` records;
  every tool that changes records `propose`s a card first and runs only after the user confirms. Its tools set an end (`end_time`, or `end_date` for a stretch), a to-do for no day (`undated`), and may delete one day of a repeating item (`only`).
  `offer_choices` shows 2–4 tappable answers and ends the turn; the tap is the user's next message.
  As in Muse, 蓮寶 acts first and the user adjusts on the card: it fills in what it can tell (a timed event is
  reminded `EVENT_REMIND_MINUTES` before, a timed to-do on time, -1 for none), several things said at once become
  several cards with one 全部確認 under them, and it asks only what it cannot tell. An unasked offer (`restrained`:
  `remember`) comes at most one per answer and not again in that thread after a no, unless the user asks.
  A sentence plain enough (one thing on a named day, a "提前一小時提醒我" at its end allowed, `OnPhone`) is carded on the
  phone with no model and no credit, also when 重試 follows a failed answer; a failure a retry replaced is not shown again;
  a greeting or thanks goes to the service's small model, free (`X-Lotus-Purpose: chat`), which hands anything more on (〔轉〕).
  The web is `web_search` (Bocha) and `read_page`, both through the service; once a question has read the journal,
  either waits on a card showing exactly what would be sent. The chat's ＋ attaches what 蓮寶 should look at:
  photos (the system picker, no permission), the camera, or a PDF (its first pages as pictures) or text file
  (`AttachmentStore`, on the phone only, under the message's id; a text file past 20,000 characters or a PDF past four pages is kept from its beginning only, which is said under it before and after sending, and told to 蓮寶, `Attachment.cut`). A picture goes to SiliconFlow's Qwen3-VL (the service
  routes it, `VISION_MODEL`); only the newest six go with a request. Adding is simply said.
  說話方式 (設定 › 蓮寶助手: short, usual or long; prose or points) changes only how long and in what form it
  answers. An answer that finishes while the app is off the screen is told once (`AnswerNotice`; on a locked
  screen only that it is ready); an answer can be shared as a picture with its sources (`AnswerPicture`).
  The empty 蓮寶 page offers three sentences that follow the time of day, a different three each day in turn and none
  of them a made-up errand of someone's (`lotusSuggestions`). Any one message can be deleted from its long-press menu
  (asked once, gone from the phone with what its cards came to; not while an answer is being written), and a whole
  conversation, 蓮寶's or a book's, from its row in the side panel. Reading back, the days opened and the place stay put
  through a page opened over the conversation and Back (`openSaver`); with the type set large, 今日一則 shows four lines.
  What the agent should and should not do (measured against Muse) is in `docs/AGENT.md`.
  Its standing instructions (`Prompt`) mirror the rules below; change both together.
- `server/` the project's model proxy (Cloudflare Worker `lotus-v2-api` at lotus-api.foyue.org): holds the
  SiliconFlow key, signs an install token, counts a daily allowance per question. `assistant/LotusService`
  is its client; a user key of their own bypasses it. See `server/README.md`. An account is optional
  (`assistant/Accounts`, 設定 › 帳號; docs/ACCOUNTS.md): a phone or email and a password, so credits follow the
  person; its session is a secret (never in a backup) that `AccountSession` adds to every request to the service.
- `feature/listen/` the 聽 tab: foyue.org's `catalog.json` (`ListenCatalog`, read once a run when the tab first opens, the last copy kept on the phone) and streaming from foyue.org/audio, with no download yet. `ListenService` (Media3 `MediaSessionService`) holds the player, so it plays on with the screen off; `ListenPlayer` is the app's one controller. A series plays on through its recordings. `ListenMemory` in `Settings` keeps only each series' place, the last series and the speed: no totals, and never counted as recitation. The small bar sits above the tabs; the whole player opens from it or the playing note. A recording over mobile data asks once a run, with its size. One voice at a time: 朗讀 or the microphone starting pauses the recording (`makeWay`), and a recording starting stops 朗讀.
- Feedback: 設定 › 意見回饋 (`FeedbackPage`: 問題, 建議 or 其他, the words, a contact if the user likes, and plainly what goes
  with it, the version, Android's and the phone's model) posts to the service's `/v1/feedback`, as the site's
  feedback.html does. When the app closed by itself, `core/CrashNote` keeps the trace on the phone and the next open shows one
  line on the 蓮寶 page (蓮寶上次意外關閉了 · 告訴我們 ✕), quiet as the update's; 告訴我們 opens 意見回饋 with the record
  attached, seen first and switched off at will. Nothing is sent by itself.
- `update/Updates` the APK's own updates (no store in between): release.json from the service
  (`/v1/app/release.json`, the same file the site's download button reads) is read at most every six hours
  in release builds; a newer version is one quiet row in 設定, a dot on its button in the side panel, and one line
  on the 蓮寶 page (新版本 · 更新) until it is taken or put aside with ✕ (`Settings.updateSetAside`, that version never again), nothing more. 更新 downloads it, checks size and SHA-256, and hands it to Android's installer
  (`installApk`, `InstallReceiver`), which asks the user; the data stays, as the key is the same.
- `reminder/` journal reminders: one exact-if-allowed alarm per item, re-derived from the database
  on boot, app update, clock/zone change; a stale alarm never shows a reminder. `Briefing` is 每日一覽:
  an opt-in note at the user's time of what today holds, made on the phone (no model), silent on empty days;
  it also keeps 齋日提醒, an opt-in note the evening before a fast or holy day (its own alarm and channel).
- `core/Lunar` the lunar calendar 1900–2100 from the Hong Kong Observatory's month table (not ICU, which differs
  in 13 years; `LunarTableTest` checks the rest day by day); `core/HolyDays` the buddhas' and bodhisattvas' days and
  the six/ten fast days; `core/SolarTerms` the 二十四節氣 1900–2100 (jjonline's table, checked against the sun's
  longitude in `SolarTermsTest`). Repeats include `LunarMonthly`/`LunarYearly`; 蓮寶 looks lunar days up with `lunar_calendar`.
- `ACTION_ASSIST` makes 蓮寶 choosable as the phone's assistant; called up, it opens a fresh 蓮寶 chat, keyboard up.
- `core/Speaker` read-aloud (朗讀) on the phone's own text-to-speech, offline zh voice preferred; one answer at a
  time, stopped when the chat is left; `append` reads an answer sentence by sentence as it streams. `core/Ear` is
  the one voice path, only while the microphone is on: the phone's own recognizer (`core/Listener`) first; where it
  is missing, fails or never answers (`ListenClock`: a recognizer gone quiet is let go, its words kept), a recording held in memory (`core/Recorder`, ended by `Endpoint` when the
  speaker pauses, never sent when nothing was said) that the service's SenseVoice makes into words. A switch with no words yet says 請再說一遍. Before the first
  recording, `RecordingConsent` (one dialog in `LotusRoot`; a switch in 設定 › 蓮寶助手 takes the yes back) says who receives it; never claim the phone's recognizer is offline. No system
  dialog. `rememberDictation` gives every box the same tap-to-dictate (the chat and the journal's quick add); what the user edits meanwhile stays theirs (`DictationText`), and sending the box or leaving the app ends the take; every
  box's microphone is one `HoldToTalk` (a tap dictates, a hold of 300 ms listens and letting go sends or saves, drawn 72dp
  off keeps the words in the box). A long press on who is being talked to at the top (蓮寶, or a book's cover) is the voice
  conversation (`feature/chat/Voice`), which reads cards out but never confirms one by voice.
- `core/ChineseScript` display-time 繁簡 conversion (`assets/script/`, OpenCC tables plus our own
  corrections in `Lotus*.txt`). Use `LocalScript.current(text)` only where corpus text is shown;
  quotes sent to the AI, saved note excerpts and searches keep the source text. Traditional words held in
  code (lunar and holy-day names, the built-in 佛號, the service's messages, fixed replies) are shown through
  `LocalInterfaceScript` (or `AppContainer.interfaceScript()` off screen), simplified when the interface is.
- `ui/lotus/` 蓮寶 itself, the 極樂世界的蓮花童子, one child everywhere, as with the 功過格: `LotusStage` is all that moves and reads
  no clock (springs at a fixed step; JVM tested), `LotusPetals` the flower, each petal placed by hand from the master when open (an ogee drawn to a point that turns back) and wrapped into the bud when shut, and `LotusPainter` draws it, keeping its paths and shaders so that a frame with nothing new allocates nothing. The child is layers (`lotus_rig_*.png`, `tools/art/RigLayers.java` cuts them from the one master and, with `posture`, from each posture's own picture on flat grey fitted to it by the head; their places are in `LotusArt`); the face and the flower are code. Postures (`LotusPosture`: seated, 合掌, 禪定, standing) share the head and come up over one another in a quarter second. Moods come from the conversation (`ui/components/LotusAvatar`: idle, listening, working, waiting, happy, sorry, plus the moments writing and greeting), derived, never stored; a short sentence of the user's own is met at once, on the phone (`momentOf`: 阿彌陀佛, 合十 or 晚安 with the palms together, thanks with a glad face; a card waiting still comes first), and it listens while words are spoken into the box (`moodWith`). Three ways it appears: `LotusBirth`, once on the first open of all, over the whole screen, hatching as a chick does (the child's shape through a large bud's petals, the child itself drawn only once the bud cracks, so that no edge of it shows past the petals before, knocking, and knocking back when a finger knocks; a seam of light at the tip, the tuft out first, then the head; the petals fall open into the seat and it sits down with a bump; under eight seconds untouched, a finger hurries it; later opens go straight to the app); `LotusHero` at the top of the 蓮寶 tab on the day's first open only (back the same day, 蓮寶 waits small in the bar and the page opens on the latest words), only a place kept in the list, as `LotusFlight` draws the one child there and flies it to its 48dp place in the bar as the list scrolls, its lower half and flower fading into the page on the way so a bust arrives (read in drawing only; `flightOf`), `LotusFigure` the same child as a bust for bars and lists, as Muse shows its own small (crown to chest, `LotusFrame.bust`, fading out below), every small one sharing one stage and painter (`smallOne`) that arrives at rest (`arriveAt`), so that opening a tab builds and animates nothing, and `LotusAvatar`, the face alone, all frugal (they only blink, every 6 to 12 s, with no glance, and ask for no frame between; every spring comes to rest once its motion can no longer be seen); and `LotusPage`, opened from the hero, where the page itself is the toy with no words: a tap on the head, tuft, bib, hand or foot moves that; a stroke of the head shuts its eyes; the bib follows a finger and swings back with its satin light; rubbing the belly makes it giggle; a petal dips under a finger, and held there the flower folds up, the child with it, to open again on letting go; the phone's lean moves hair, bib and petals. Two fingers drawn together, a greeting, or the words of a dedication after a sitting (never from the 功過格) bring the palms together. It never leaves the flower: a finger drawn up its body stands it on the seat, drawn down it sits with a bump, or from sitting crosses its legs, and a tap brings it back to sitting; left standing it sits again by itself, and now and then, left alone by day, it gets up to look about. Flowers come down (雨天曼陀羅華), oftenest at dawn (常以清旦): one may rest on its crown, others land in the held-out bib (衣裓) and are tossed up and away; a lean or a finger's wind carries them; none is counted or kept. The flower keeps a lotus's hours (`nightCloseOf`, our design, not scripture): open by day, half shut at night. Left alone by day it comes to sit still (禪定) after 30 s, at night it yawns and sleeps after 45 s, and either way at last asks for no frame; opened in the small hours it is asleep and a touch has it rub an eye, with nothing said. While a recording plays on 聽 it listens with its tuft swaying. With a card waiting or an answer under way, the hero opens 蓮寶's panel instead. What it wears (`LotusLook.kt`, keys stored in `Settings`, never renamed): a finger across the bib turns it over to the next, a finger across the flower sends the next colour through it petal by petal. The nine lotuses are free for good, have no names on the screen and rank nothing. Bibs are plain, sewn in code (`BibWork`) or one for each holy day (on when that day first opens, gone the day after), all free. No use-time or practice unlocks, no levels, no draws, no limited sales. Nothing here is counted or earned. Under "remove animations" everything arrives at once.
- `ui/` theme, navigation (`Navigator`: per-tab back stacks, entries own ViewModelStores), shared components.
  Every tab wears `TabTopBar` (≡ for the side panel, 蓮寶 as a bust with no name, one action; a tap on 蓮寶 anywhere opens `LotusPage`, or with a card waiting or an answer under way its panel, and a long press on a chat's 蓮寶 is the voice conversation) over a `PageTitle`, except the
  journal, whose one bar (≡, year (and 佛曆) over month, which opens its menu, the view icon, ＋) leaves the month its height; the side
  panel (蓮寶, the books that can be asked, and the side chats, and, as in Muse, every row one line (its name alone, a second only for a card waiting), at its foot settings, a search over the words of every conversation (`ChatDao.searchWords`, either script; the words sought are set in bold in each result, and a result opens in place, its day unfolded, the message on a soft ground for a moment, `ChatJump`) and a new side chat; the tabs are not repeated there,
  and settings open from nowhere else; its search shows only once anything has been said, a quiet pill between settings and the new chat that opens into a box above the keyboard; 關於我 opens from 設定 (below 蓮寶助手) and from 蓮寶's panel) lives in `LotusRoot`, which slides the page aside for it, putting the keyboard away, and `LocalShell` lets any bar open it or 蓮寶's panel. The row of what is open is marked (`openOf`), a book's last line loses its [1] marks (`panelLine`), and a card still waiting for a yes is said on its conversation's row in place of the last words (`waitingCards`). A side chat is its name alone; a long press renames or deletes it. In a book's or a side chat, the panel opens from the same ≡ at the top right.
  The look is white and restrained: the interface is black, white and grey (`Lotus.colors.accent` is
  ink); colour belongs to the user's categories (`CategoryColor`: Lifebear's 48, six to a row; words on a bar
  are `onShade`, black or white at 4.5:1, and a pale shade's ring is drawn darker by `outline` to show at 3:1;
  the 12 earlier keys still resolve, each to one of the 48) and to a few 蓮寶 brand moments (`lotus`). In the calendar, colour = category, shape = type (an
  event is a bar, a to-do a ring). Stickers (`StickerArt`) come in themes, one icon each at the tray's foot, and every theme, now and later, is one page that scrolls, never turns; a theme holds as many as it truly needs, around thirty at most, and is not filled out to a number. 預設 is the reader's own
  days as flat objects (`sticker_*`), 極樂世界 ten scenes the 阿彌陀經 names (`sticker_bliss_*`). A placed sticker stores its key, so keys never change and a theme brings its own. The other pictures are 蓮寶's own days in the Land of Bliss, as the Dunhuang murals of the Pure Land
  draw it (蓮寶 is the murals' 化生童子; a petal floats by each, 雨天曼陀羅華), with no figure of a buddha or bodhisattva: empty pages (`spot_*`) are moments. The bottom tabs are plain ink marks as Muse's are plain (`ui/TabIcon.kt`: a chat bubble, a mala, a leaf with today's day on it, a thread-bound 經冊, headphones), five in all; chosen, ink comes up from the foot and the thing does what it does (a bead passes along the string, the leaf turns, the book opens, the ear cups close), only because it was chosen, never because of anything done, in 160 ms while the page has already changed. Function icons are one set with them. A set is drawn on flat
  mid-grey in one ChatGPT conversation and cut with `tools/art/Moments.java`. The shelf's books (`book_*`) are the same hand.
  Type is six sizes (`Theme.kt`: 24, 20, 18, 16, 14, 12); what the reader reads at is the reader's own setting.
  Pages move at Lifebear's rhythm (`LotusRoot.pageMotion`: 200 ms decelerating; in from the right, back out to it,
  editors rise from the foot, tabs switch at once, as the finger lands and not on letting go; as Muse's, a tab tapped gives a light tick as the finger lands and the icon gives a little, with no ripple, and tapped again goes to its first page, then its start, `Navigator.tap`, `OnTabReselected`); every menu is `LotusMenu`, one rounded white card that grows out of what opened it in 150 ms and folds back in 120 ms. It is a gesture as well (`menuPress`, `MenuTouch`): on a button in a bar a finger landing opens it, slid to a row and let go chooses it, let go anywhere else nothing has happened; a tap still opens it for a second tap, and TalkBack and a keyboard go through the button's own click. A long-pressed row's menu takes the same slide. Not on anything a finger lands on to scroll, such as the journal's chips, which stay a tap. A row with `checked` leaves the menu up, its tick drawn on. Icons are one set in `LotusIcons` (24 grid; a selected tab icon is
  solid, a resting one `iconFaint`, Muse's lighter grey; the tab row is inset 32dp as Muse's is), every line through one pen, `tools/icons/pen.py`, the 功過格's brush made small: an iron-wire line (鐵線描) with a small tip at each end and a long closed line left a little open (氣口), written out as filled shapes, as a vector can hold no line whose width changes. Signs are Tabler Icons (MIT) from `tools/icons/tabler/`; what a practitioner has to hand is drawn as itself (`OWN` in `tools/icons/tabler.py`: a 毛筆, a temple bell, a thread-bound book, a mala, a one-stroke ring), no 法器 as a button's picture and no small wooden fish. Add a mark there and rerun the script (`--sheet` draws them all to look at); no Material icons.
- `AppContainer` is the manual DI graph; screens get ViewModels via `lotusViewModel { }`.

## Rules that are not negotiable

- **User data is sacred.** Every Room schema change ships a migration and a migration test.
  Never enable destructive fallback. Persist before claiming success.
- **Recitation counts are exact.** Only `RecitationCounter` writes them, in order, one op at a time; a
  correction within the last seven days goes through it too, all or nothing.
  Audio playback or a scheduled practice is never counted as recitation.
- **No secrets in the APK.** Model/API keys live server-side only.
- **Citations must be verifiable.** An AI answer that quotes the corpus links to the exact
  article/paragraph and the quote is checked against the local text before it is shown as a quote.
- **蓮寶's rules are the ten wholesome deeds (十善).** `Prompt` lists what each means for the assistant.
  They are practised, never shown or explained: no rules card, no value statements in the UI. 蓮寶 is a
  善友 (a friend who keeps the ten) in conduct only.
- **Agents never impersonate a master.** They answer "according to the 文鈔 …", not as 印光大師.
  No karma diagnoses, fortune-telling, rankings or guilt mechanics (no streak penalties).
- **What the app has today is free.** Only value-added services added later are bought with credits, each tried first and paid once (`/v1/unlock`, kept for then). Credits are bought in 設定 › 積分 (`ShopPage`, as Lifebear keeps its coins: what is held; 兌換, what credits are exchanged for once, each drawn as it is (today the 念佛蓮花; stickers and looks may come), only from bought credits, never the daily free ones; the packs, one row each with its price on a button; a redeem code; 積分記錄, a day's questions as one line, `creditLines`), every pack at the one rate so none is marked better, paid on Stripe's page in the browser and added by its webhook once (`/v1/shop`, `/v1/shop/checkout`, `/v1/stripe/webhook`, which also takes back what a refund in Stripe paid for, once, from what is left); until Stripe's keys are set it says it cannot be bought yet. Reciting, reading, dedication, the 功過格 and backups are never sold; practice never earns anything.
- **Writes proposed by the assistant need visible confirmation** before they touch the journal.
- UI copy is in `res/values/strings.xml` (Traditional Chinese default). The simplified interface,
  `values-b+zh+Hans` (mainland phones, or 系統設定 › 語言 for the app on Android 13+), is generated from it:
  rerun `python3 -I tools/script/hans_strings.py` after any change (mainland wording in `tools/script/hans_terms.txt`);
  `HansStringsTest` fails while the two differ. 蓮寶 is told to answer in simplified on that interface.
  Scripture text keeps its source script; display-time conversion is a separate concern, and until the user chooses it follows the interface (`ScriptMode.defaultFor`: a phone in another language gets the Traditional interface and Traditional scripture).
- The audience is everyone of roughly 16–50 (so including some under 18), not seniors in particular. Design for
  everyone: follow Material sizes, honour the system font scale, ≥48dp targets, clear labels. Wherever an icon can
  stand for words it does (as in Muse's icon-only bottom bar), wrapped in `Tip`/`TipIconButton` so it keeps a TalkBack
  name and shows it on a long press; dialog confirmations and destructive actions keep their words.

## Testing

- JVM tests for logic (`app/src/test`), instrumented tests for Room/UI (`app/src/androidTest`).
- When reporting results, say which ran where (JVM, emulator, real device) and what was mocked.
