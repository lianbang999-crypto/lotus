# Performance

How fast the app starts and what it does on the way, measured rather than guessed. Begun 2026-11-28.

## How it is measured

Always on a release build (`./gradlew :app:assembleSiteRelease`), on a throwaway emulator, never on one holding beta
data. A debug build is not minified and runs very differently.

- **Cold start**: `adb shell am start -W -n org.foyue.lotus/org.foyue.lotus.MainActivity`, its `TotalTime`, after
  `am force-stop`. The launch screen stays until the first page can be drawn whole (`MainActivity.holdLaunchScreen`),
  so this is the time to a finished page, not to a blank one.
- **Ready**: the moment the launch screen lets go, from the process's own start
  (`SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()`), logged for a measurement only and never
  committed. It leaves out the drawing of the first frame. On an emulator that drawing is done in software on the
  computer's CPU, takes about 300 ms and varies a lot, so this is the steadier figure.
- **As a fresh install**: `cmd package compile --reset`, then the profile put in place as profileinstaller does it
  (`am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE -n org.foyue.lotus/androidx.profileinstaller.ProfileInstallReceiver`),
  then `cmd package compile -f -m speed-profile`. Without the reset, the runs before have already taught the phone
  which code is hot, and every build looks the same.
- **Where the time goes**: `atrace --async_start -a org.foyue.lotus gfx view am wm dalvik res sched`, start the app,
  `atrace --async_stop`, then the main thread's slices and its running and sleeping time read from the text.
- Fifteen runs of each build, the two installed in turn, three rounds of five; the median is what is reported.

## 2026-11-28

On the emulator `lotus-minimal-1128` (API 35, 4 cores, software rendering), fresh install, 15 runs each:

| | before | after |
|---|---|---|
| 蓮寶's pictures ready | 297 ms | 187 ms |
| Ready (launch screen lets go) | 349 ms | 244 ms |
| Cold start, `TotalTime` | 637 ms | 624 ms |

`TotalTime` hardly moves on the emulator, because its software drawing of the first frame takes the rest and
competes for the same CPU. A phone's GPU draws that frame in a few tens of milliseconds, so the time saved before it
is what a user sees.

What was found and changed:

- **The journal's widget watcher was built on the main thread** (`TodayWidget.watch`): building the database and
  registering with it took 25 to 55 ms of `LotusApp.onCreate`. It now registers in the background.
- **蓮寶's 19 picture layers were decoded one after another**, and only once the first page had begun to compose, while
  the launch screen waited (8 MB decoded). They are now decoded side by side, and `LotusApp` begins as the process
  starts, so the page usually finds them ready. The database is built in the background then too, so the first thing
  that asks for it on the main thread does not build it there.
- **The dynamic shortcut** (the counter on a long press of the icon) is published off the main thread.
- **The look read before the first frame** (`runBlocking` on `appLook`) is read once, not again on every
  recomposition of the root.
- **A baseline profile of the app's own code.** Until now only the libraries' profiles were in the APK, so none of the
  app's code was compiled ahead of time. Measured: with everything compiled ahead (`-m speed`) the app is ready at
  174 ms against 260 ms interpreted (`-m verify`). The profile from `:baselineprofile` adds about 5,000 of the app's
  methods to what the phone compiles (13,538 methods against 8,547). On the emulator, whose CPU is fast, that alone
  is worth about 18 ms; a phone's slower cores spend longer interpreting, so it gains more there, but that has not
  been measured on one.

What was looked at and left: the frames that follow the first are 20 to 40 ms on the emulator, but the main thread
runs for under 1 ms of each (17 ms in all over 650 ms); the rest is the emulator's software rendering.

## The baseline profile

`app/src/main/generated/baselineProfiles/baseline-prof.txt`, written by `baselineprofile/` (a `com.android.test`
module with `BaselineProfileGenerator`, which starts the app, opens each tab and scrolls it, opens a book and an article
and the counter). It is used by both builds. profileinstaller puts it in place on a phone the site's APK was
installed on, and ART compiles it when the phone is idle; Play puts it in place at install.

To make it again, after screens have changed a good deal, on a throwaway emulator whose adb port is one adb finds by
itself (5554 to 5585, as `emulator -port 5584`):

```sh
ANDROID_SERIAL=emulator-5584 ./gradlew :app:generateSiteReleaseBaselineProfile
```

If Gradle's run reports that no rules were generated (seen once here, when the adb server restarted mid-run), run the
generator directly and copy its file into place:

```sh
adb install -r app/build/outputs/apk/site/nonMinifiedRelease/app-site-nonMinifiedRelease.apk
adb install -r baselineprofile/build/outputs/apk/site/nonMinifiedRelease/baselineprofile-site-nonMinifiedRelease.apk
adb shell am instrument -w -r -e androidx.benchmark.enabledRules BaselineProfile \
  org.foyue.lotus.baselineprofile/androidx.test.runner.AndroidJUnitRunner
adb pull /storage/emulated/0/Android/media/org.foyue.lotus.baselineprofile/BaselineProfileGenerator_generate-baseline-prof.txt \
  app/src/main/generated/baselineProfiles/baseline-prof.txt
```

The generator writes nothing to the journal and counts nothing; a step that cannot find what it looks for is passed
over.

## 2026-12-09: 聊天的延遲

The user said the chat was too slow. Nothing about it had been measured, so the first thing was to count what each
question actually sends and where the waiting goes. On a question that needs a lookup, the old shape was:

| | chars sent | what waits |
|---|---|---|
| the instructions | 7,406 | — |
| the tools' JSON | ~7,500 | — |
| the wallet | — | one network hop to a single global Durable Object, **before** the model was asked |
| round 1 | ~15,000 + the conversation | the model reads it all, calls `ask_scripture` |
| round 2 | ~15,000 + the conversation + the passage | the model reads it all again, then answers |

So ~15,000 characters of fixed prefill, paid twice or three times for one question, and the wallet's hop in front of
every one of them. Four changes, each measured by what it removes rather than by a stopwatch (the model's own speed
is not ours to measure, and it varies hour to hour):

- **Questions the phone answers whole** (`LocalAsk`, `LocalAnswer`): 「今天有什麼安排？」 and 「這個月念了多少佛？」 are a
  count of rows and a sum of the counter's numbers. Answered on the phone: no request at all, no credit, and they
  work offline. `LocalAsk` decides, and only where it is sure — a second clause, 怎麼辦, or anything asking to change
  something goes to 蓮寶 as before. Being wrong here is the one real risk, so it is held to its cases
  (`LocalAskTest`): a question sent to 蓮寶 is only slower, but a question answered here that 蓮寶 should have
  answered is answered badly.
- **Tools by set** (`ToolPick`, `AssistantTools.specsFor`): 聽, the web and 記功課數 are offered only to a question
  that points at them — **about 4,200 characters off most questions**. The journal and the books are offered to every
  question on purpose: a tool not given is a tool 蓮寶 cannot look in, and 不妄語 would leave it answering from
  memory. The tool descriptions themselves were looked at and left nearly alone: only the confirmation-card
  sentences the instructions already carry came out (~90 characters). They are not where the fat is.
- **A 請教 is searched on the phone first** (`AppContainer.passagesFor`, `found` in the brief): the phone searches its
  own books before the question goes out and puts at most three passages' ids and excerpts in the instructions, so
  the common question is **one round instead of two** — about 15,000 characters and a whole model round trip saved.
  Citations are unchanged: those lines are pointers, and the instructions require `read_passage` before quoting, so
  every `[n]` still resolves to text the phone checked (AGENTS.md: citations must be verifiable).
- **The wallet counts while the model is already reading** (`untilBegun` in `server/src/index.ts`): the charge and the
  upstream request now go out together, and the request is aborted if the verdict is not ok — **one network hop off
  every question**. And the quick model answers ordinary talk while the careful one answers a 請教 (`modelFor`); only
  a brief that says which (`v` ≥ 6) is routed, so an older app and the web keep the careful model.

### 2026-12-09，第二批：寒暄送出去的字

審查提示詞時量到的：一句「謝謝」送 7,615 字，比一個正式回答（7,534）還多。寒暄走快模型、一個工具都沒有，卻收到
整套工具協議。提示詞拆成幾段之後（docs/PROMPTS.md「分成哪幾段」）：

| | 之前 | 之後 |
|---|---|---|
| 一句寒暄 | 7,615 字 | **1,997 字** |
| 一個回答 | 7,534 字 | 9,205 字 |

回答那一欄變多，是因為加了三段新的內容（用戶的安危、臨終與助念、你會做的事）；它在固定不變的前段，模型服務的
快取吃得到。寒暄少掉的 5,600 字則是每一句寒暄都真的省下來，而且那 5,600 字講的全是它不能調用的工具——很可能正是
它該轉不轉、不該轉又轉的原因。

Measured from here on by `UsageLog.round`: every round records which bucket it fell in (1/2/3/5/8/15/30 seconds) to
the first word and to the last, counts only, no content (docs/INSIGHT.md). The buckets are what the beta will show;
there are no figures yet, because the log starts with this version.

## Still to measure

- The same figures on a real phone, a slow one above all, where the profile should count for more.
- The chat's own buckets once the beta has used this version: to the first word and to the last, by 請教 and
  everything else (`UsageLog.round`, the section above).
- Scrolling the journal's month and a long article, and the first open of each tab, by frame times
  (`dumpsys gfxinfo org.foyue.lotus framestats`) on a phone rather than the emulator.

## 2026-11-28: the 放生池

Same method, on a throwaway emulator (API 35, software rendering, so only the change between builds means anything):
`dumpsys gfxinfo framestats`, the render thread's time a frame (issue draw commands to frame completed), medians over
ten seconds with the day's fifteen fish in the water.

| | before | after |
|---|---|---|
| The pond, render thread a frame | 168 ms | 90 ms |
| The market, render thread a frame | 178 ms | 68 ms |
| Full-screen pictures of the water painted, three openings | 15 to 18 | 1 |

The UI thread was under 1 ms a frame throughout; all the cost was in drawing.

- **A fish's scales** were a hundred or so separate stroked curves, drawn twice (the edge and the light on it). Found by
  switching each part of a fish off in turn: the scales were two thirds of the pond's frame, everything else small.
  They are now one 32 × 40 tile of the same arcs, a mask coloured as it is drawn, repeated over the body, turned and
  sized to the fish (`ScaleNet`), mipmapped so a small fish does not shimmer.
- **The water was painted again at every height the page passed through** as it opened (the tab bar sliding away under
  it, 834 to 914 dp) and as it closed, each a new 10 MB picture and 35 to 55 ms of painting, and the picture painted
  ahead on the 功課 page never matched. It is laid out at the window's size now.
- **The pond's kept pictures** (the water, the small waters of the map and the cards) are let go when Android asks the
  app to save memory.
- **The market's thirteen basins** each painted the same bowl with the brush every frame; the bowl and the mist are
  painted once and laid down as pictures.
- Strokes and small lists made anew every frame in the pond's drawing are made once.

### A water of hundreds (11-29)

The small pond now holds 360 and the sea 1,800 (docs/POND.md, 下一輪規劃). Same method, the throwaway emulator, the
pond with a seed of fish written in for the check and taken out after:

| | render thread a frame | UI thread a frame |
|---|---|---|
| 16 fish | 117 ms | 1.3 ms |
| 360 fish, every one in sight drawn whole | 306 ms | 4.4 ms |
| 360 fish, as shipped | 146 ms | 2.5 ms |

- **At most 150 swim** (`PondStage.ACTIVE_MOST`); the rest are kept as written, out in the rest of the water, and one
  comes back in place of one out of sight every few seconds. A JVM run of 360 took about 3 ms of steps a second, 11 ms
  with food on the water: the stage is not the cost.
- **Neighbours by grid** (`layGrid`): each looks at the cells round it, not at every other fish.
- **The water goes on past the screen** (`side`), so about three dozen are in sight; those past the sides are not drawn.
- **Plain fish** (`drawFish(plain = true)`): all but the 14 nearest the top are a body, a tail, eyes and a round or two
  of their markings down the back, with no clip, scales, fins, light or deep shadow. This halved the crowd's frame.
- **Drawn between steps** (`blend`): the stage steps at 120 a second; a 90 Hz frame holds one step or two in turn, and
  drawn at the last step alone the fish judder. Each is drawn where it is between the last two steps.


### Adding to the journal (11-29)

The user felt the journal catch when an event or a to-do was added. Profiled on the debug build (`simpleperf record
--app … -e cpu-clock -g`, the emulator `lotus-qa-20261121`), saving a line from quick add over the month:

- **The tabs and the month were laid out again at every keyboard of the sheet.** `LotusRoot` hid the tabs whenever any
  keyboard was up, and quick add is a window of its own whose keyboard the page sees too: opening the sheet, choosing a
  kind (the menu took the focus and the keyboard went) and saving each took the tabs away or brought them back, and the
  month under the dim, its rows sized by the room left, was composed and measured again, all 42 cells. `TabBar`,
  `WeekRow` and `DayCell` stood in the profile of a save; after the change `TabBar` is gone from it. The tabs now step
  aside only for a keyboard that came up while the page's own window had the focus (`pageKeyboard`).
- **The kind menu dropped the keyboard**, and with it the sheet by the keyboard's height, and left it down once 日程 was
  chosen. Quick add's menus now leave it up (`LotusMenu(keepsKeyboard = true)`).
- **The month's summaries and the open day's pages were worked out on the main thread**, once for each table that
  changed in a write (every repeat laid out over three months or more); they now run on `Dispatchers.Default`, and a
  cell whose day is unchanged is skipped (`DaySummary` compared by what it holds, the stretches' lanes kept as the same
  map while equal, no cell lambda holding the whole look).

Frame times on that emulator are mostly its software drawing (the render thread's time is spent in the kernel's GPU
pipe; Lifebear on the same kind of emulator showed 93% of frames late switching its own editor's kind), so no frame
figure is given here; a release build on a phone is still to be measured.
