# assistant — 蓮寶

> One module of Lotus V2 (蓮寶). What the app stands for, how it is built and run, and the rules
> no module may break are in `AGENTS.md` at the root of the repository.

`assistant/` 蓮寶: OpenAI-compatible streaming client with tool calling, the agent loop
(`AssistantEngine`) and its tools (`RecordTools`). One switch decides what 蓮寶 knows of the user —
設定 › 蓮寶助手, 讓蓮寶了解我 (`Settings.knowsMe`, on unless turned off, the user 2026-12-09) — and with it
on every kind of record is 蓮寶's to read, the diary and 反省 with them; turned off, the reading and
remembering tools are not even offered (`RecordTools.specsFor`) and an older model that asks for one
anyway is declined without reading. The 功過格's beans are never read either way: no tool reads them.
The 功過格's beans are the one kind it never
reads, and they are kept out by type (`data/BEANS` in `RecordDao.readable`), not by a flag on a row —
they used to fall out only because they carried `aiReadable` 0, so taking that flag out opened them
until a test caught it. What 蓮寶 must not do with what it does read is in its instructions
(`server/src/prompts/baolian.ts`): not repeat it back, not appraise it, never measure the user by the
十善. Every tool that changes
records `propose`s a card first and runs only after the user confirms. Its tools set an end (`end_time`, or `end_date` for a stretch), a to-do for no day (`undated`), and may delete one day of a repeating item (`only`). A count the user says themselves (「剛念了五百聲」, 「補記昨天一千聲」) is `count_recitation`: a card first, then `RecitationCounter.reciteAndWait`, so nothing says it is kept before it is; the number is always the user's own word (a duration is asked about, never converted), the 功課 one they already keep (`practiceNamed`, either script) so its unit stays theirs to set, and the day today or one of the six before (`editableDays`). It came with `Prompt.VERSION` 3.
`summarize_period` answers 「我這個月都在忙什麼」 with the shape of a span —件數 by kind, the categories
most used, the 功課 each in its own unit, the titles and days of what was written, and the article being
read now — counts and titles, never a word of what a page says (`Prompt.VERSION` 7). `recitation_stats`
carries the user's own 定課 target and today's count with it from 7 on, so 「今天的定課還差多少」 has an
answer; a 功課 with no target of its own carries none, and nothing is ever suggested.
`offer_choices` shows 2–4 tappable answers and ends the turn; the tap is the user's next message.
Words sent while 蓮寶 is still answering stop it where it is and go next (`interrupt`), rather than coming back
to the box for the user to stop it by hand first: the screen's one end button is the arrow while there is
anything to send and the square only when there is not. It is `send`'s own path (`say`), so a card it had put up
counts as unconfirmed and a lookup cut off is answered as interrupted, and it is queued behind the run it
stopped, so the half answer is saved before the new message. `send` itself still refuses while a run is going,
which is now only the race between the screen's check and its send.
`open_page` leaves a door under the answer (`OpenPage`, `Prompt.VERSION` 5): one button to a day of the journal,
待辦, the counter, 功課記錄, 下載經書 or 關於我, one to an answer at most. 蓮寶 never moves the page itself — the user is
reading the answer, and taking the screen from them would be taking it — so the door's words are written on the
phone from its page (`routeOf`), never by the model, and the tap is the user's; the service's words say not to
claim a page was opened. The web has none of this and stays at `v` 4.
Of the Dharma 蓮寶 speaks on a source, but it does not reach for one unasked (the user, 12-08: 主聊天遵循十善就可以，
在有必要的時候才引經據典): feelings, family, work, the body, how the app works and ordinary talk are answered plainly
in its own words on the ten deeds, with no lookup, no quote and no [n]; `ask_scripture` is for a question that names
the books or a master, a point of doctrine (名相, 對不對, 怎麼修, 戒律), a talk the user wants to think through, or a
line that truly helps what is in front of them. 不妄語 is unchanged: without a lookup it never says what a master
said, what the texts teach, or writes an [n], and where it is unsure it looks.
A card that wrote a reminder says, once it is kept, that the phone would show nothing while notifications are off,
with 開啟通知 beside it (`writesReminder`, `ui/components/ReminderOff`, read again at every return, so it goes as soon as they are on); a reminder written by hand says the same, in the same words, where saving will not put Android's own question: quick add once it has been refused, and the editor below Android 13, which has none to put;
several of them say it once at the group's foot. An answer that came back with nothing in it and asked for nothing is
kept as failed rather than left as silence under the question, so 重試 stands there (the web's engine does the same).
What the model is sent of a long talk is `AssistantEngine.window()` (`Window.sent`): the last
`WINDOW_TURNS` questions within about `WINDOW_CHARS`, each whole from the user's message on, shortened
**before** they are fitted — an earlier question's long tool results kept as their gist and its own words cut
at `OLD_TEXT_CHARS`, the current question's whole — so one long result of three days ago no longer pushes a
whole question of today out. What still does not fit leaves the user's own words behind: `Window.earlier`,
the last few lines they said, goes in the brief as context the service's words say not to answer again.
The first question of every day before the newest carries its date (`（2026-12-05）` in the message sent,
nothing stored), since a conversation goes on day after day and would otherwise read as one long today; an
earlier question's attached file goes as its opening only. An answer the user stopped in the middle carries a
line saying so (`STOPPED`), without which the model reads half a thought as all 蓮寶 had to say and tends to
say it over, or to go on with what the user did not want to hear; only where they have said something since, as
a stopped answer with nothing after it is waiting for 重試, which asks the question again. An answer the model had to stop at its length ceiling (`finish_reason: length`) says so and offers 接著寫: it is still a
whole message (`MESSAGE_CUT` in its `error`, so no device's schema changes), the line under it says it is unfinished,
and 接著寫 (`AssistantEngine.carryOn`) runs one more round with no tools whose words are told to go on from its last
character rather than start again (`resume` in the brief); the rest comes as an answer of its own under it and the
half answer is left as it stands. An answer that was cut while asking for a tool is not marked, as the card is what
the user answers (the web's engine does the same).
聽 is in 蓮寶's hands too (`ListenTools`, joined to `RecordTools` by `ToolBox`): `find_recordings` (the catalog by name in
either script, `matchSeries`, with where the user left each and what is on), `play_recording` (a series from a recording,
where it was left by default, or the channel; with a timer, minutes or to the end of the recording) and `control_playback`
(pause, resume, next, previous, timer). They touch nothing kept, so they run at once with no card, as a hand on the
player would, and the bar over the tabs shows it; mobile data asks as ever (`ListenPlayer.playAsked`). 暫停, 繼續播放,
下一集 or 上一集 said plainly, when it fits what is playing, is done on the phone with no model and no credit
(`listenCommandOf`, `ListenTools.onPhone`, `saidOnPhone`; a bare 繼續 is not one). A recording 蓮寶
started drops under its own voice for 90 s (`speakOver`, `spoken`) instead of stopping for it, and the voice conversation
rests rather than listen over it. Listening is never counted or praised.
As in Muse, 蓮寶 acts first and the user adjusts on the card: it fills in what it can tell (a timed event is
reminded `EVENT_REMIND_MINUTES` before, a timed to-do on time, -1 for none), several things said at once become
one card (`ChangeGroup`, the user, 11-28: 「一下子出好多件事，一張卡片就夠了」): a line to each, marked as the journal marks it
(a ring for a to-do, a bar for an event, in its category's colour), a tap on a line opening the editor and its ✕ leaving
that one out, then one 確認 and one 不要 for the rest; one thing alone keeps its own card, and it asks only what it cannot tell. An unasked offer (`restrained`:
`remember`) comes at most one per answer and not again in that thread after a no, unless the user asks.
A sentence plain enough (one thing on a named day, a "提前一小時提醒我" at its end allowed, `OnPhone`) is carded on the
phone with no model and no credit, also when 重試 follows a failed answer; a failure a retry replaced is not shown again;
a greeting or thanks goes to the service's small model (`X-Lotus-Purpose: chat`), which hands anything more on (〔轉〕):
it costs `PRICE_CHAT`, one credit, since nothing the user says is answered by a free model any more (the user, 12-08: the
free models' per-minute limit is fixed however much the account holds, so it was the `rpm limit exceeded` the chat kept
meeting); handed on, that credit is paid back by the service and only the question that follows is charged, and with the
credits gone the refusal is said under the greeting itself rather than asked a second time (`tryClosingSmallTalk`);
keeping 關於我 is the one thing still free to the user, as 蓮寶 asked for it and they did not;
a word about how the user is (`OnPhone.FEELING`: 我好累, 心裡好亂, 睡不着, the body, home, something hard) never does, short
as it is, since taking up what was said is 蓮寶's own work, and the small model is told to hand such a line on as well.
The web is `web_search` (Bocha) and `read_page`, both through the service; once a question has read the journal,
either waits on a card showing exactly what would be sent. The chat's ＋ attaches what 蓮寶 should look at:
photos (the system picker, no permission), the camera, or a PDF (its first pages as pictures), a text file or a Word .docx (its words, read on the phone by `Docx`)
(`AttachmentStore`, on the phone only, under the message's id; a text file past 20,000 characters or a PDF past four pages is kept from its beginning only, which is said under it before and after sending, and told to 蓮寶, `Attachment.cut`). Wherever words are cut to a length (an attachment, quick add, a diary page), `core/Clip` cuts them, never through the middle of a character, and the page says the rest did not come in. A picture goes to SiliconFlow's Qwen3-VL (the service
routes it, `VISION_MODEL`); only the newest six go with a request. Adding is simply said.
蓮寶 is someone to talk with as well as an assistant (the user, 11-28: 「不只是助理，還是可以聊天的…修行生活，人生的各種問題都可以和他聊」, and 「要更簡潔」): told of feelings, family, work or doubts in practice, it takes up what was said in a line or two and asks one question at most, before any teaching or advice, scripture only when asked or when a line truly helps; it picks up 關於我 naturally, claims no feelings of its own, says nothing intimate, and lets a talk end when the user does (the 聊天 rules in `server/src/prompts/baolian.ts`).
說話方式 (設定 › 蓮寶助手: short, usual or long; prose or points) changes only how long and in what form it
answers, in characters: short 40 for a chat and 60 for a question, usual (the default) one to three sentences and 80 for a chat and 150 for a question (250 where a quote needs its context), long 400, and a short line always answered short; the service's `MAX_TOKENS` is 1024, only a stop for a model that forgets. An answer that finishes while the app is off the screen is told once (`AnswerNotice`; on a locked
screen only that it is ready); an answer can be shared as a picture with its sources (`AnswerPicture`).
The empty 蓮寶 page offers three sentences that follow the time of day (the hour's 今天有什麼安排 left out where today's own question already asks it), a different three each day in turn and none
of them a made-up errand of someone's (`lotusSuggestions`); a book's empty page offers three questions of its own, a different three each day (`bookSuggestions`), over a box that says 問這部書…. Any one message can be deleted from its long-press menu
(asked once, gone from the phone with what its cards came to; not while an answer is being written), and a whole
conversation, 蓮寶's or a book's, from its row in the side panel. Reading back, the days opened and the place stay put
through a page opened over the conversation and Back (`openSaver`); with the type set large, 今日一則 shows four lines.
What the agent should and should not do (measured against Muse) is in `docs/AGENT.md`.
Its standing instructions are put together on the service (`server/src/prompt.ts`, the words in `server/src/prompts/`,
which are not published; docs/PROMPTS.md): the app sends only what is true now (`PromptBrief`, `lotus` in the body of
`/v1/lotus/chat/completions`, its `v` the tools the app has, raised with new words on the service first, so deploy the
service before the app), and a service that has no such door answers 404 rather than 蓮寶 answering with no rules. That
door is the only one: a key of the user's own was taken out (12-08), so every question goes through the service, which
holds the key that pays for the model, and no key of anyone's is kept in the app. A phone that asked with its own key,
蓮寶's model's or 文鈔's, needs nothing of the user when it updates: neither key is read any more (`AppContainer.scripture`
asks 文鈔 through the service's door as it asks 大安's), both are deleted at the next start (`core/forgetOwnKeys`,
`SecretStore.OWN_KEYS`, from `LotusApp`), and the install's token and the account's session are left as they are, so
nothing is cleared, reinstalled or signed in to again. `NeedsKey` is kept only because older rows hold its name. The words mirror the rules in the repository's `AGENTS.md`; change both together. The app counts the times the service
could not be reached, by day and network (`ReachLog`), and tells it once it can (`/v1/reach`; 數據 shows them), to see
whether mainland phones get through.
