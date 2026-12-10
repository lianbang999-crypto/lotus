# core — the calendar, the voice, the language, 繁簡 and the usage log

> One module of Lotus V2 (蓮寶). What the app stands for, how it is built and run, and the rules
> no module may break are in `AGENTS.md` at the root of the repository.

## The lunar calendar, holy days and 節氣

`core/Lunar` the lunar calendar 1900–2100 from the Hong Kong Observatory's month table (not ICU, which differs
in 13 years; `LunarTableTest` checks the rest day by day); `core/HolyDays` the buddhas' and bodhisattvas' days and
the six/ten fast days (`fastKind`: a day of the six is 六齋 within the ten as well, the four the ten add 十齋, so the month's cells and a week's heads write 六齋 or 十齋 in a holy day's red (`holiday`) beside the date, in the lunar day's place, a 節氣 or 初一's month it moves going under the date, and the day's and the drawer's lines say 六齋日 or 十齋日 with the holy day in that colour; a holy day's name in the month and the week's band is white on a red bar as Lifebear marks a holiday (`HolyBar`), and Sunday and Saturday are Lifebear's red and blue, each taken just dark enough for 4.5:1 (11-28; the 敦煌 look keeps its own); 設定 chooses the six, the ten or neither); `core/SolarTerms` the 二十四節氣 1900–2100 (jjonline's table, checked against the sun's
longitude in `SolarTermsTest`). Repeats include `LunarMonthly`/`LunarYearly` and `LunarTwiceMonthly`, which is 初一十五 itself: the two days of
every lunar month that are kept together, one record and not two, naming its own days rather than the day it was
written on (`lunar_twice_monthly` to 蓮寶, from `Prompt.VERSION` 4). 蓮寶 looks lunar days up with `lunar_calendar`.

## 語言與繁簡

`core/AppLocale` the one language choice (設定 › 顯示 › 語言; `AppLanguage`: 跟隨系統, 繁體中文, 简体中文, English),
which settles the interface, the script of every passage and the language 蓮寶 falls back to (docs/LANGUAGE.md). From
Android 13 on the phone keeps it (`LocaleManager`, the per-app language 系統設定 shows, `res/xml/locales_config.xml`) and
recreates the pages itself; below 13 it is kept in a preferences file of its own and `AppLocale.wrap` wraps each context
that loads strings (`LotusApp` and `MainActivity` in `attachBaseContext`, `ReadAloudService`, and `locale.strings()` for
the notifications, the widget and what is sent to 蓮寶 — one context held for the app's life, whose resources are looked
up afresh, so a notice posted after a change is in the new language). There is no 經文繁簡 setting any more.

`core/ChineseScript` display-time 繁簡 conversion (`assets/script/`, OpenCC tables plus our own
corrections in `Lotus*.txt`). Use `LocalScript.current(text)` only where corpus text is shown;
quotes sent to the AI, saved note excerpts and searches keep the source text. What it converts to follows the chosen
language (`AppContainer.scriptMode`), not a setting of its own; 蓮寶's answers go through it too (`AnswerText`), so a
quote it copied out of a 繁體 book is read in 簡體 by a 簡體 reader. A book the user added themselves is the one text
left as written: `ReaderScreen`/`BookScreen` give it `ScriptDisplay.Source`. Traditional words held in
code (lunar and holy-day names, the built-in 佛號, the service's messages, fixed replies) are shown through
`LocalInterfaceScript` (or `AppContainer.interfaceScript()` off screen), simplified when the interface is.

## Read-aloud and the voice

`core/Speaker` read-aloud (朗讀) on the phone's own text-to-speech, offline zh voice preferred; one answer at a
time, stopped when the chat is left; `append` reads an answer sentence by sentence as it streams. `speakAs` says
which of two kinds of sound it is (`Speaker.Voice`): a book read aloud is what the user sat down to listen to, so
`USAGE_MEDIA` as a recording is, while 蓮寶 in the voice conversation is `USAGE_ASSISTANT` — music is ducked
rather than stopped, and the phone's echo canceller knows to take that voice back out of the microphone, which is
what lets the user cut in by speaking. Nothing heard is
always said once, in as few words as a notice holds (`Speaker.Trouble`): no engine or no Chinese voice at all
(`NoVoice`), or a voice that could not say the words (`Silent`, most often one that needs a network on a phone that
has none), which before only ended the reading in silence. `core/Ear` is
the one voice path, only while the microphone is on: the phone's own recognizer (`core/Listener`) first; where it
is missing, fails or never answers (`ListenClock`: a recognizer gone quiet is let go, its words kept), a recording held in memory (`core/Recorder`, ended by `Endpoint` when the
speaker pauses, never sent when nothing was said) that SenseVoice makes into words — on the phone itself where the
user asked for the voice pack (`core/LocalVoice`, `core/SherpaVoice`, `core/VoicePack`; docs/VOICE-OFFLINE.md), so
that one can speak with no network, and otherwise through the service. The pack needs no `RecordingConsent`,
whose question is about a recording leaving the phone; so a pack that cannot read a take ends that take rather
than sending what was never agreed to. The model is not in the APK: it is the download pack 設定 offers free, the
book packs' road (a list, a SHA-256 for each file, nothing in place until every file has come). A switch with no words yet says 請再說一遍.
`Recorder.untilSpoken` is the voice conversation's other ear, open only while 蓮寶 itself speaks and only to hear
whether the user has begun: every stretch of sound is measured for loudness and dropped, so no take exists and
nothing could be sent, which is why it needs no `RecordingConsent` (that is about sending one). It opens the
microphone for `VOICE_COMMUNICATION` with the phone's `AcousticEchoCanceler` and `NoiseSuppressor` on, leaves
`GRACE_MS` at the start unjudged while the canceller settles, and asks `Endpoint` for speech twice the room's bar
(`OVER_OUR_VOICE`) held `OVER_OUR_VOICE_MS`, so what the canceller leaves of our own voice, a cough or a cup set
down is not the user cutting in. A phone with no canceller at all never opens it and keeps the tap. Before the first
recording, `RecordingConsent` (one dialog in `LotusRoot`; a switch in 設定 › 蓮寶助手 takes the yes back) says who receives it; never claim the phone's recognizer is offline. No system
dialog. `rememberDictation` gives every box the same tap-to-dictate (the chat and the journal's quick add); what the user edits meanwhile stays theirs (`DictationText`), and sending the box or leaving the app ends the take; every
box's microphone is one `HoldToTalk` (a tap dictates, a hold of 300 ms listens and letting go sends or saves, drawn 72dp
off keeps the words in the box). A long press on who is being talked to at the top (蓮寶, or a book's cover) is the voice
conversation (`feature/chat/Voice`), which reads cards out but never confirms one by voice.

## Insight: what is counted during the beta

Insight (docs/INSIGHT.md; the user, 11-21, for the beta: 「完善對用戶的畫像和了解」): during the beta
always sent, with no first-open dialog and no switch (the user, 11-21). `core/UsageLog` counts on
the phone by day which pages open (`Route.usageKeys`: the page's kind, and which book, article, series or agent) and how long
each tab is in sight; `AppContainer.reportUsage` sends the kept fortnight at most every four hours, with what the database says of
each day (records made by kind, questions by agent, the day's whole recitation) and the phone and its settings (`usageProps`), to
`/v1/usage`, kept per install (and account) 180 days; a crash goes to `/v1/crash` at the next open. Never sent: what any record,
diary, photo, conversation, 功過格 bean or line or 關於我 holds, or where the phone is. The site's `admin.html` reads it: 數據's
使用情況 (who comes back, what is used, how phones are set), 用戶 (accounts and phones, searched; one page each with its use,
credits, payments, feedback and crashes; credits given or taken with a reason, `admin` in the record, shown as 蓮寶送的; sessions
ended; an account stopped with a reason it is told at sign-in, `disabled`; deleted), 閃退 (grouped by where, `crashKey`), and
全部回饋 filtered and searched, with a status shared with its post, a note, a reply mailed to the writer and deletion.
