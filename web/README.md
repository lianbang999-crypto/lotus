# 蓮寶 on the web

Why and what in `docs/SYNC.md` (網頁版). Static files, TypeScript bundled by esbuild, no framework and nothing from
another party: the page is built with `textContent` only, under a CSP that allows its own two files and the service.

**Used with an account alone (the user, 11-20: 「登錄就能使用」).** Signing up (a phone number or an email and a password,
the password held to the service's rule here, `passwordProblem`; an email's code asked for next, or put off), signing in,
a password forgotten (the email's code and a new password; the vault, still sealed under the old one, then opens with the
recovery code and is sealed again with the new), and turning sync on for an account that has none: the plain words of
docs/SYNC.md, then the recovery code shown once, and only once it is written down is the data key, sealed with the
password and with the code, given to the service; if another device began sync meanwhile, its key is opened instead.
An install token the service no longer knows is replaced once by itself. 帳號 (a page of 設定) holds a new password (the data key sealed
again with it in the same step), a new recovery code (the password proving it), signing out, and at its foot deleting
the vault's copy or the account, each asked once.

**The journal:** the month (categories' colours, events as bars, to-dos as rings, stretches, lunar days, 節氣, holy days
and fast days as the account's `journal.fastDays` says, what repeats daily only in today's cell, stickers in their cells),
the week and the day (`src/timeline.ts`, the app's `Timeline`: a band of what has no hour, a stretch one bar through its
days, 24 hours with a ruler, overlapping items side by side by the app's `timelineBlocks`, a line at now, opening two
hours before now or at the earliest item; a click on an empty half hour adds an event there), a day's list (to-dos,
events, diaries with the hour written and their first photo, notes, and only that a day holds 功過格 beans, never them),
待辦 (with 已完成), and 搜尋 over titles, words and quoted passages (not the 功過格; plain matching, no 繁簡 folding yet).
The view last used is remembered in this browser alone; a second click on a calendar's tab is today.

Written here, each said in one line with ↶ (which stays while the pointer rests on it or it has focus):
- **Quick add** (`src/quick.ts`, the app's `QuickParse` case for case, `test/quick.test.ts`): one line, what it heard in
  one grey line under it (kind · day · time · reminder), the return key keeping it and leaving the box for the next, ✎
  opening the editor with what was heard; what it could not place is said and left in the title; a diary's words open
  the diary page. A new item with an hour is reminded as the app's `defaultRemind` says.
- **The editor** (`src/editor.ts`, the app's `ItemEditorScreen`): 待辦 or 日程, the date (or 不定日子), the time and an
  end with how long it makes, a stretch's last day, repeat (and until), reminder (set here, given on the phone) and
  category, shown as rows once set and until then as one strip; a start moved keeps the item's length; a to-do ticked in
  it; Esc or ✕ over an unsaved change asks 保存 or 不保存. A repeating item changed from a later day changes from that day
  on (`src/agenda.ts` `split`, the app's `Agenda.split`: the old ends the day before, ticks and skipped days from that
  day go with the new); a one-off to-do moved keeps its tick (`saved`, `keepDone`); a save keeps every column the web
  does not show. 刪除 goes at once, or 只刪這一次 on what repeats.
- **Diaries and notes** (`src/diary.ts`): a title if one likes, the words, and up to 20 photos three to a row, opened on
  black with ← →, taken off with ✕. Photos are kept byte for byte, named as the phone names them
  (`<13-digit time>-<8 hex>.<kind>`), sealed into the vault when the page is saved and before its rows
  (`Vault.putFile`, one file for the same photo twice), and opened from the vault as a page shows them (`Vault.file`,
  checked to be what its name says). Only the photos taken off on the page go; one that came meanwhile stays. Nothing of
  a page being written is kept on the computer: leaving it unsaved is asked.
- **Categories** (from the editor's 管理分類…): a name of up to 12 and one of the 48; deleting one asks once and leaves its
  records uncategorized, as the phone does. **Stickers**: the app's own 34 (`src/stickers.ts`, held to `StickerArt`),
  put on the day chosen from a tray of its two themes, taken off from the day's list.
- A tick where a to-do stands, in the list, the band or the hours.

**蓮寶's conversation** (`src/chat.ts`, `src/lotus.ts`, `src/tools.ts`, `src/talk.ts`; the app's 蓮寶 tab and
`AssistantEngine`): the account's one main thread (`assistant.main_thread`, shared by every device; begun here with its
first word if no device has begun it), each day a page, today's words open and earlier days folded to one line (the last
seven one by one, older ones a line a month). Asked through the service's `/v1/lotus/chat/completions` with what is true
now (`briefOf`: today, the lunar day, the categories, the tags most used, 關於我 chosen for the question as
`MemoryRank` chooses, the answer's length and form from the shared settings) and `v` 2, the instructions put together
there and the account's credits counted as the app's are; greetings go to the small model, free (`isSmallTalk`), and a
plain sentence (明天三點看醫生) is carded here with no model (`onPhone`), both case for case from the app's
`OnPhoneTest`. The tools offered are the app's own words for what the web can carry out: `query_records`,
`list_agenda` (only what the user lets 蓮寶 read), `lunar_calendar`, `ask_scripture` (文鈔 and 大安 through the service's
`/v1/ask/…`; no book is on this computer, so every source is `verified: false` and no quote is set as scripture),
`create_record`, `update_record` (a repeating item changed from a later day split as the editor splits it),
`set_todo_done`, `delete_record` (or one day of it), `offer_choices`, `remember` (at most one unasked, none after a no)
and `forget`. Every change is a card (the app's words: 新增日程, 原為, 那天已有…, 確認 / 不要, 全部確認) and is written only on
the yes, together with the outcome the model then hears (`confirmed`); a new message answers an open card as 用戶沒有確認.
Sources an answer points at fold under 「依 N 篇原文」, numbered on through the turn (`renumber`, the app's
`TurnSources`), a mark naming no source not drawn; 複製 and 朗讀 (the computer's own voice) under the newest answer, 重試
after a failure (which is then not shown again), ■ while an answer is written. 關於我 opens from beside the box: every
entry the user's to change or delete, or add. Every message is a row of the vault, written as the phone writes it, so the
phone shows the same conversation. Not here yet: attachments (shown on the phone only), the web search (it waits on a
card on the phone; the service's door is not open to pages), the books on this computer (`search_corpus`,
`read_passage`), 聽 and the recitation record (`recitation_stats`), the voice, a card adjusted in the editor, 存成筆記, side chats and the
book agents' own conversations, and keeping 關於我 in the background (the phone does it from what it hears).

**How a change goes (`src/vault.ts`, as the app's `SyncEngine`):** one action at a time, each working out what it
changes from the rows as they stand when its turn comes (a tick and a deletion in quick succession once left the tick
behind). It is sealed and kept here first (`pending`), with the moment it was made; then, a few seconds after the last,
each sync pulls and sends. A pulled row overrules a change waiting here unless that change was made after it (the later
change stands, not the later sync); a sent change is stamped from the moment it was made by this browser's clock
(`src/clock.ts`, the app's `Hlc`). Rows carry every column as the app's schema has them (`src/rows.ts`, `SCHEMA`), held
to the exported schema by `test/rows.test.ts`, so a phone takes them as its own. A file whose last row went from here
is deleted from the vault a minute after that is sent, if nothing names it then (so ↶ still finds it). On a borrowed
computer a change is sent at once and said to be kept only once the service has it; leaving with one unsent is asked.
A redraw (a sync coming in) keeps what is being typed in every box, its focus and its cursor.

**What it keeps:** in IndexedDB, the install token, the account's session, this browser's device id and clock, the
vault's four keys as CryptoKeys that cannot be exported, the rows as the vault sent them and the changes made here, both
**still sealed**; they are opened in memory at each visit, so nothing readable lies on the disk. Signing out clears all
but the install token and the device id, and asks first when changes have not gone. "這台電腦不是我的" keeps nothing at
all. (`docs/SYNC.md` planned SQLite in the browser. Decided against, 11-20: a journal is small enough to work out in
memory, and SQLite would lay the words on the disk in the clear or need a seal of its own; the sealed rows and the
sealed outbox give what it was for, changes kept until sent, with nothing readable at rest.)

- `src/days.ts` the app's `Lunar`, `HolyDays`, `SolarTerms` and `Recurrence`, held to them by `test/days.test.ts`
  (their tables read from the Kotlin files, their tests' cases).
- `src/vault.ts` the account (sign-up, sign-in, reset, password, recovery code, deleting) and sync (write, pull, push).
- `src/keep.ts` IndexedDB, or memory alone. `src/clock.ts` the clock. `src/rows.ts` rows as the phone holds them.
- `src/journal.ts` the journal from the opened rows, as `Agenda` works it out; `src/agenda.ts` what a change writes.
- `src/quick.ts` quick add's hearing; `src/editor.ts` the editor; `src/diary.ts` a diary page and its photos;
  `src/timeline.ts` the week and the day; `src/stickers.ts` the stickers (their pictures copied from the app by `build.mjs`).
- `src/talk.ts` the conversations and 關於我 from the rows; `src/lotus.ts` the brief, the service and the loop;
  `src/tools.ts` 蓮寶's tools; `src/chat.ts` the page. `test/lotus.test.ts` the loop against a stand-in model.
- `src/listen.ts` 聽 as the app works it out: foyue.org's catalog, each series' record and painted label (the app's
  `record_label_*`, copied by `build.mjs`), 晝夜六時 on the app's `LiveSchedule`, and `listen.memory`, the shared setting
  holding where each series was left, the speed and the heard ticks, in the app's JSON; `src/player.ts` the one `<audio>`
  of the visit, the wall, a series' page, the player and the bar at the foot. `test/listen.test.ts` holds them to the
  app's ListenLiveTest, ListenCatalogTest and DiscTest.
- `src/books.ts` the books (`Library`: `library.json` and one file a book, made from the app's corpus by `books.mjs`,
  each source id found as `CorpusStore.articleIdForSource` finds it, a quote's paragraph as `TextLocator` finds it);
  `src/reader.ts` the shelf (the app's covers, titles down the slip by `slipColumns`), a book's contents narrowed by a
  word in either script, an article 原文, 對照 or 白話 at the reader's size, a passage opened lit, 問蓮寶 and 複製 on each
  paragraph; `src/fold.ts` 繁 to 簡 character by character from the app's `TSCharacters.txt` (made by `tools/fold.mjs`).
  `test/books.test.ts` holds them to the app's ShelfLineTest and TextLocatorTest.
- `src/marks.ts` what the reader keeps, as the app keeps it: a 劃線 or 筆記 is a `note` record naming its article and
  paragraph, its words whole in `refQuote` and its place in `data` (`PassageMark`, found again by its words, the app's
  `locate`); bookmarks are the shared `reader.bookmarks`; where an article was left `reading_position` (its paragraph:
  the phone's offset is in its own pixels) and the day it was opened `reading_day`. `test/marks.test.ts` holds them to
  the app's PassageTest.
- `src/gate.ts` the way in; `src/account.ts` 帳號; `src/main.ts` the journal; `src/ui.ts` what every page is made with.
- `src/shell.ts` the frame: the five tabs or the rail, each page's bar, the side panel and `openMenu`/`menuButton`;
  `src/settings.ts` 設定 and its pages; `src/icons.ts` the app's own icon set, written by
  `python3 -I tools/icons/tabler.py --web web/src/icons.ts` (never edited by hand; add a mark to `WEB` there and rerun).
- `test/sync.test.ts` browsers of one account against the service's own Worker and Durable Objects, run in-process.
- `dev/seed.ts` a throwaway account with a journal, on the service run on this machine only.

```sh
node --experimental-strip-types --experimental-sqlite --test sync/seal.test.ts web/test/*.test.ts
npx --yes -p typescript@5.6.3 tsc -p web/tsconfig.json
node web/build.mjs                                       # web/dist, for lotus-api.foyue.org
node web/build.mjs --service http://127.0.0.1:8787/v1    # for the service on this machine
cd web && npx wrangler@4.45.0 deploy                     # web/dist to app.foyue.org (the service first)
```

The books are built from the whole corpus where it was built (`build/corpus/corpus.db`, see AGENTS.md), otherwise from
what the APK carries and the packs in `build/books`; build it before deploying, or the site carries only the APK's books.

The conversation, here: the service on this machine has no model key, so give it a stand-in that answers as told
(`--var UPSTREAM:http://127.0.0.1:<port> --var MODEL_KEY:<anything>`; a few lines of node answering OpenAI's stream
format), never the real key.

Looking at it here: run the service (`docs/SYNC.md`, 在這台電腦上對一遍), seed an account
(`LOTUS_SERVICE=http://127.0.0.1:8787/v1 LOTUS_SEED_OUT=<a file outside the repo> node --experimental-strip-types web/dev/seed.ts`),
build for that service and serve `web/dist` on port 5598 (`lotus-web` in `.claude/launch.json` serves a copy from a
scratch folder, since the preview cannot read inside Downloads). The service lets a page call only the install, account
and vault doors, 蓮寶's question, the two books and the day's credits (`WEB_DOORS`), and only from `https://app.foyue.org` and port 5598 on this machine (`WEB_ORIGINS` in
`server/src/index.ts`).

**Where it is served:** app.foyue.org (the user, 11-21, choosing it over a path on foyue.org), a Worker of its own,
`lotus-v2-web` (`web/wrangler.toml`), with no code: Cloudflare serves `web/dist` with what `dist/_headers` says (the CSP
with `frame-ancestors`, which a meta cannot; the hashed files and books cached for good, the page and `library.json`
never). The keys live per origin, so the host carries nothing but these pages: foyue.org's `analytics.js` and `sw.js`
never reach it.

**Not yet checked:** a row or a photo written here arriving on a phone (the same sealing and row shapes as
`sync/device.ts`, whose rows a phone took on 11-20, the columns held to the app's schema, the photo's name to the phone's,
and `sync/device.ts` read back what the pages wrote on 11-21; but no phone has run against these pages yet), and an
email's code for real (the service on this machine sends no mail; the tests put the code in its store). Reminders are
given by the phone alone; the web only sets them.

**Not yet checked (the conversation):** a real model behind it (walked through on 11-21 against a stand-in: a greeting,
a card confirmed and opened in the journal, a reading tool, a failure and 重試, 關於我, phone width; `sync/device.ts` read
back the thread, its messages, the setting and the record), the books' real answers through the service, and the phone
showing a conversation begun here. The service's words for 蓮寶 still speak of the phone (下載經書, the books on the
phone); a brief field for where it is asked from would let them speak of the web, on the service first.

**Reading (11-21):** walked through against the service on this machine and a stand-in model: the shelf, a book's
contents narrowed by a 簡體 word for 繁體 titles, 對照 line by line, 問蓮寶 handing a passage to the conversation,
`read_passage` answering with [1] under 「依 1 篇原文」 and 打開原文 opening the letter at its first paragraph, lit, at
phone width too. Not here yet: 劃線, 筆記 and bookmarks (records and settings the app keeps; they would sync), 朗讀,
search across the books, a book of the user's own.

**What the reader keeps (11-21):** words chosen on an article's page bring a small bar (劃線, 筆記, 問蓮寶, 複製);
a 劃線 is drawn under the words and a tap rubs it out; a 筆記 stands under its paragraph; each paragraph has 書籤 and 筆記
among its tools, with a ribbon on a bookmarked one; a book's page lists its 劃線與筆記, bookmarks first, and its contents
mark an article holding a bookmark; the shelf opens with 接著讀, where the reader was last, here or on the phone; a reading
note in the journal opens its passage. Walked through against the service on this machine and read back by
`sync/device.ts` in the app's shapes (offsets checked against the source text). Not checked: a phone drawing these.
Not here: 朗讀, search across the books, exporting a book's notes.

**聽 (11-21):** the catalog comes through the service (`/v1/listen/catalog`, as foyue.org sends no CORS headers), the
recordings from foyue.org itself (`media-src`). Walked through against the service on this machine: the wall with
晝夜六時 and 接著聽, a series' page, a recording played from foyue.org, a seek, 1.25×, a pause by hand, 接著聽 coming
back with 聽到 10:02, `sync/device.ts` reading `listen.memory` back in the app's JSON, the channel with its timetable,
phone width. Not checked: a phone reading that place (same JSON, same setting row), the lock screen's controls, the
sleep timer running out, a network lost and found. Not here: the 敦煌 look's wall and murals, the machine with its
tonearm, winding the disc, 看文 beside a lecture.

**Also 11-21:** 蓮寶's brief says `web: true`, so the service's words speak of what the web has; a manifest and the
mark's icons let the page stand on a home screen (where Safari does not clear what a site keeps after seven days);
the page asks the browser to keep its storage (`navigator.storage.persist`) on the user's own computer.

**經文繁簡 (11-21):** scripture is shown 照原書, 繁體 or 簡體 (Aa in the reader's bar, this browser's own choice, until
chosen following the browser's language as the app follows the phone's), by the app's own tables (OpenCC's with the
app's corrections, merged by `build.mjs` into `script/*.txt`, fetched only once a converting mode is chosen;
`src/script.ts`, held to the app's ChineseScriptTest by `web/test/script.test.ts`, and checked to convert every
paragraph of every book exactly as the app's tables do). For the eye only: a 劃線 drawn on 繁體 keeps the book's own words
and source offsets (each run of text keeps its way back, `Lettering.mapped`), and 問蓮寶 and quotes stay as printed.
聽's titles and a book source under an answer are lettered the same way.

**功課 (11-21):** the counter (`src/counter.ts`, `src/practice.ts`, held to the app's RecitationCounterTest by
`web/test/practice.test.ts`): a 功課 chosen among the three and the account's own (`counter.phrases`, `names`, `units`,
`goals`, shared), its id worked out from its name as `PracticeId` does; today's count told on the app's own painting
of the string of 108 beads or the wooden fish (`src/counterArt.ts`: CounterArt's beads, tassel, fish and mallet and
LedgerArt's brush, line for line on a 2D canvas, painted once into sprites at the size shown and dimmed for a dark page as
`Tones` dims them; `src/counterStage.ts`, the app's CounterStage, held to its CounterStageTest by
`web/test/counterStage.test.ts`: the string turns and swings, the mallet falls and the fish gives, only on what is kept,
a frame asked for only while something moves, still under reduced motion), which of the two chosen by two small paintings
beside the name and kept by this browser (`lotus.counterMode`), as the app keeps it per phone; a click or the space bar
(a ring's or pedal's keys) counting, ×1 or ×10 for a name; each count queued and written before
the next as a sitting and this browser's own part of it (`recitation_part`, its device the vault's), the number moving
only once kept; 撤銷 for a little while, never into yesterday or another 功課; 改數目 for seven days; 結束本座 saying
what the sitting held and opening the 回向偈 or 蓮池大師's 發願文 from the books; 自定義功課 with its unit. Checked
in the browser against the service run here, `sync/device.ts` reading back the sitting and its part. Not here: the
lotus (exchanged on the phone), the goal's painted lotus, sounds, the timer and censer, 一字一下, the quiet page, renaming or removing a 功課.

**功過格 (11-22):** put on or away from 功課's own row (＋, 安排; `practice.modules` and `practice.ledger`, shared, as
`PracticeModule` keeps them), and then a page of its own (`src/ledgerPage.ts`): the day's bowl, the two beans waiting at
its foot and this month's 琉璃甕 between them, painted as the app paints them (`src/ledgerArt.ts`, LedgerArt line for
line on a 2D canvas through the brush in `src/brush.ts`; the bowl's beans lie and roll as `BeanPile` has them,
`src/beanPile.ts`, plain fixed-step arithmetic hashed by Java's own `hashCode`, so a bean lies where it lies on the phone;
no tilt, as a computer is not held), all that moves in `src/ledgerStage.ts`, a frame asked for only while something does,
lying in the hour's light (`hourLight`). A click on a bean puts it down: it flies, is written as a `merit` or `fault`
record (never readable by 蓮寶) and lands only once kept, and a slip under the bowl gives its hour, a line to write,
its day (moved to an earlier one, with ↶), the 回向偈 for a white one or the counter for a black one, and 拿掉. A bean in
the bowl clicked rises over the rim to be read on the same slip, its bean clicked to turn it over; a click anywhere else
puts it down. One line of a vow hangs over the bowl on a cord (`practice.ledger.vow`). Drawing the bowl down pours the
day into the jar, with 撤銷, and the first opening on a new day pours the last day by itself (`ledgerView`,
`practice.ledger.pouredAt` and `seen`, as `LedgerJar` works it out). The day's slip opens its list (the rows, 其他日子's
calendar dotting days that hold a bean, the broom clearing the day with 撤銷, and 開示, `LEDGER_TALKS`, in the reader's
script); the jar opens the month's record (two heaps by colour, `heapShares`, then the days with their beans and lines),
and its 甕架 the year's jars on planks, sealed once their month is gone. An earlier day is its own bowl with no jar,
補記, opened from the journal's day or the calendar; 功課 brings back today's. No number anywhere. `web/test/ledger.test.ts`
holds it to the app's LedgerJarTest and LedgerShelfTest. Not here: the water, sounds, the jar taken up in the hand and
poured by colour, the pour by standing the phone up, the old reflections' ten marks (their words are shown).

**As an app (11-22; the user: 「把我們的網站做成一個類app應用吧，包括菜單設置等等」):** the site wears the app's frame
(`src/shell.ts`). On a phone's width (under 860px) the five tabs stand at the foot over the safe area, 蓮寶, 功課, 手帳,
經書 and 聽, as the app's plain ink marks (`TAB_INK`, the app's `TabIcon` paths through the same pen, today's day on the
leaf); chosen, ink comes up from the foot in 160 ms and the mala's beads pass one after another, only because it was
chosen. A tab is taken as the pointer lands (a keyboard's click still goes through), and pressed again it goes back to
its start: the shelf, the wall of 聽, or the calendar and then today. On a computer's width the same five stand down a
rail at the left with their names, the mark at its head and 設定 at its foot. The tab bar lies outside `#app`, so a sync
redrawing the page never replays a mark. Each page has one bar (`topBar`): ← on a page within a page, otherwise ≡ on a
phone opening the side panel (蓮寶, then 設定 at its foot, the account and whether this computer keeps anything in quiet
words; Esc or a click outside closes it), the title, and on the right what the page does: 手帳's 月 週 日 待辦 搜尋 as tabs
on a computer and as one view menu on a phone, 功課's ＋ (安排); 念佛 and 功過格 stand under 功課's bar only once the
功過格 is on. Every menu is `openMenu`, the app's `LotusMenu`: one rounded card that grows out of its button in 150 ms and
folds back in 120 ms, a press opening it and a release on a row choosing it, a click for a second click, arrows and Esc
from the keyboard, a tick on what is chosen. Icons are 48px, as the app asks.

**設定 (11-22):** the credits as the app's 商店 shows them, one total and how many 蓮寶 questions it is (`/v1/quota`,
`creditsOf`, asked at most once a minute), then 顯示 (經文繁簡, this browser's own; 手帳's 農曆與佛菩薩聖誕, 每天都標農曆 and
齋日, the shared `journal.lunar`, `journal.lunarDaily` and `journal.fastDays`), 蓮寶助手 (說話方式, the shared
`assistant.answerLength` and `assistant.answerPoints`), 關於我 (the `memory` rows, the user's own and 蓮寶's apart; one
added, one rewritten in place, which makes it the user's own, or one deleted with ↶; 由蓮寶整理 is the shared
`assistant.memoryAuto`, the organizing itself done by the phone), 帳號, and 意見回饋 and the Android app on the site. Its
foot says which build this is (`LOTUS_BUILD`, the commit `build.mjs` was run on) and whether this computer keeps the
data. Each setting written as a `setting` row, so the phone takes it up. `web/test/settings.test.ts`. Not here: sounds,
reminders, 每日一覽, the look (素白 only), 商店, the counter's own settings.

**介面文字 (12-06; the user: 「要，跟隨瀏覽器語言」):** a browser whose first Chinese is simplified (zh-CN, zh-SG,
zh-Hans, plain zh) is given the simplified interface, as a mainland phone is given the app's values-b+zh+Hans; any other
keeps the traditional one. 設定 › 顯示 › 介面文字 holds 跟隨瀏覽器, 繁體 or 简体, this browser's own, and starts the page again
on a change. The words are still written once, in traditional, and turned as they are shown (`src/hans.ts`), exactly as
tools/script/hans_strings.py turns the app's: hans_terms.txt first, then OpenCC's t2s table, both put into the page by
`build.mjs` (not fetched, so nothing is painted traditional first). Only the interface is turned: the user's words, 蓮寶's
answers, scripture and 聽's titles (lettered by 經文繁簡, which follows the same browser language until chosen), and every
box being typed in stand as they are, so nothing turned is ever saved. 蓮寶 is told `simplified` and answers so; a first
word chosen from the conversation's suggestions is sent as shown. `web/test/hans.test.ts` holds every line of the app's
interface, turned here, to the line the app's own simplified file has.

**What the eye meets (12-06):** 素白 still, with the app's own pictures: 蓮寶 on its lotus, palms together, on the way in
(beside the form on a computer, with what the web holds) and on a conversation's empty day (with three first words one
might say, on a conversation never begun, never after); its face beside each of its answers and while it thinks (three
dots breathing, still under reduced motion); a list in an answer set as a list. 晝夜六時's card holds its watch's painting
(ListenDaily's `WATCH_MURALS`), and on a computer the day's panel ends with its lunar month's painting and flower
(MonthPainting's 十二月花, lifted off its paper by its mask). The shelf is pale wood; a diary or note in a day's list is
drawn as a written page, not a box to tick; the buttons once written as a letter (✕ ‹ › ✎ ↶) are drawn in the app's
pen (`ui.ts`). On a computer, ← and → turn the calendar's month, week or day and T comes back to today, never while
typing or in a dialog.

**Next:** 商店. Still missing from the journal: tags, moving a
sticker, choosing a month from a small calendar, a diary's draft kept while it is written (it would need a seal of its
own to lie on the disk).

## The whole module in one paragraph

This is the paragraph the repository's `AGENTS.md` points at: enough to work out whether this
module is the one a task touches, without reading the rest of this file.

`web/` 蓮寶 on the web (`web/README.md`, docs/SYNC.md 網頁版): static TypeScript, no framework, `textContent` only under
a strict CSP, served on app.foyue.org (`web/wrangler.toml`, a Worker with no code), where nothing else runs beside it. It signs in by login key as the app does
(`sync/seal.ts`, which takes CryptoKeys as well as bytes), opens the vault, keeps its keys as CryptoKeys that cannot be
exported and the rows still sealed in IndexedDB (nothing at all on a computer that is not the user's), and shows the
journal as the app has it: month, week and day (`src/timeline.ts`), 待辦, 搜尋, quick add hearing as `QuickParse` does
(`src/quick.ts`, held to its cases by `web/test/quick.test.ts`), the editor (`src/editor.ts`; a repeating item changed from a
later day split there by `src/agenda.ts` as `Agenda.split` does), diaries and notes with photos sealed into the vault before
their rows (`src/diary.ts`, `Vault.putFile`), categories and the app's stickers. `src/days.ts` is the app's lunar calendar, holy days, 節氣 and repeats, held to
the Kotlin tables and cases by `web/test/days.test.ts`; change one, change both. 蓮寶's one conversation too (`src/chat.ts`, `src/lotus.ts` as `AssistantEngine`,
`src/tools.ts` the app's own words for the tools the web can carry out; every change a card first, written on the yes;
each source found in the books the site serves and verified only where its words are, `read_passage` as the app's;
held by `web/test/lotus.test.ts`), and 經書 (`src/books.ts`, `src/reader.ts`: the app's corpus as one file a book made by
`web/books.mjs`, the shelf, contents narrowed in either script, 原文/對照/白話, a source opened lit; `web/test/books.test.ts`),
its 劃線, 筆記, bookmarks and the place an article was left kept as the app keeps them (`src/marks.ts`, held to the app's
PassageTest by `web/test/marks.test.ts`), and 聽 (`src/listen.ts`, `src/player.ts`: the catalog through the service's `/v1/listen/catalog`, the recordings from
foyue.org, 晝夜六時 on the app's timetable, places in the shared `listen.memory`; `web/test/listen.test.ts`), 經文繁簡 by the
app's own tables (`src/script.ts`, `web/test/script.test.ts`; display only, marks kept in source offsets), and 功課's counter
(`src/counter.ts`, `src/practice.ts`: the shared `counter.*` settings, ids as `PracticeId`, each count written in turn as a
sitting and this browser's own `recitation_part`; `web/test/practice.test.ts`, as RecitationCounterTest), told on the app's own
painting of the beads or the wooden fish (`src/counterArt.ts`, CounterArt and LedgerArt's brush on a canvas; `src/counterStage.ts`
as CounterStage, `web/test/counterStage.test.ts`; change the app's painting, change this), and the 功過格 put on from 功課's
安排 (`src/ledgerPage.ts`: the bowl, beans and jar painted as LedgerArt by `src/ledgerArt.ts` and `src/brush.ts`, lying as
`BeanPile` has them, `src/beanPile.ts`, moving in `src/ledgerStage.ts`; records, the jar and the pour worked out as `LedgerJar`
in `src/ledger.ts`, held by `web/test/ledger.test.ts`; never readable by 蓮寶). It wears the app's frame (`src/shell.ts`; the user,
11-22, 「做成一個類app應用」): the five tabs at the foot of a phone's width as the app's ink marks, or down a rail at the left on a
computer's, taken as the pointer lands; one bar a page (← or ≡ for the side panel, the title, the page's actions); every menu
the app's `LotusMenu` (`openMenu`, press and slide); its icons the app's own set, written by `tools/icons/tabler.py --web`
into `src/icons.ts`. 設定 (`src/settings.ts`) holds the credits, 顯示 (經文繁簡 per browser, the journal's shared lunar and
fast-day settings), 蓮寶助手's 說話方式, 關於我 (the `memory` rows) and 帳號, each shared setting written as a `setting` row. Its brief
says `web: true`, so the service's words name only what the web has. The service lets only the install,
account and vault doors, 蓮寶's question, the two books and the day's credits be called from it (`WEB_ORIGINS`, `WEB_DOORS`). It stands alone with an account: sign-up, reset, turning
sync on (the recovery code shown first), a new code or password, deleting. Writes go as `SyncEngine`'s do: kept here
sealed (`pending`), one action at a time worked out from the rows as they stand, then pulled and sent, the later
change standing; rows carry every column of the app's schema (`web/src/rows.ts`, `SCHEMA`, held to
`app/schemas` by `web/test/rows.test.ts`: a Room version raised needs it raised too), and a deletion takes its
record's children. No SQLite in the browser, so nothing readable lies on the disk. `web/test/sync.test.ts` runs it
against the service's own Worker in-process.
