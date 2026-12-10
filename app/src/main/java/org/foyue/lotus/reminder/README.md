# reminder — alarms, 每日一覽 and 齋日提醒

> One module of Lotus V2 (蓮寶). What the app stands for, how it is built and run, and the rules
> no module may break are in `AGENTS.md` at the root of the repository.

`reminder/` journal reminders: one exact-if-allowed alarm per item, re-derived from the database
on boot, app update, clock/zone change; a stale alarm never shows a reminder. A reminder has two buttons, with the
app left closed: 完成 on a to-do ticks that day as the journal does (`Agenda.setDoneNow`), and 10 分鐘後
(`Reminders.later`, `LATER_MINUTES`) brings the same reminder back once, on an alarm of its own that shows only if
the item still stands as it did (a restart in between lets it go). `Briefing` is 每日一覽:
an opt-in note at the user's time of what today holds, made on the phone (no model), silent on empty days;
it also keeps 齋日提醒, a note the evening before a fast or holy day (its own alarm and channel), on at 20:00 until
turned off in 設定 (the user, 11-26: 「這些節日默認桌面提醒用戶」; off is stored as `FAST_EVE_OFF`, as no value means
never chosen; as it was never asked for, Android's own question is never put cold: at a later start the app says
first, in its own words, what will be reminded and when (`ui/components/NotifyAsk`, 開啟通知 and 稍後, said once,
`notifyExplained`), and only 開啟通知 puts Android 13's question (`notifyAsked`); 設定 › 提醒 keeps the same words
and the same button beside 齋日提醒 for whoever chose 稍後). Its note
reads one line of 印光大師's or 大安法師's own, a different one each such evening (`assets/daily/eve.txt`, hand-chosen
from the books the APK carries, by kind: 齋 for the fast days, a holy day's own by the start of its name, 聖 for any
other; `EveWords`, each kind's cycle in `Settings.eveRead`, every line once before any again; shown only once its words
are found exactly in its paragraph on the phone, `CorpusStore.holds`, lettered as the interface is, with the book's title).
蓮寶 chooses among them on the phone, with no model: a line may say what it speaks to (地藏, 吃素, 放生…), and one that
meets what the user keeps (their own 功課 and today's 定課 蓮寶 may read, 關於我, the last five articles read, 放生 once the
pond has had a day; never the 功過格 or a diary; `AppContainer.keptForEve`, `speaksTo`) comes first in its cycle; none of
it leaves the phone. A tap opens tomorrow in the journal, 開示 the line's article at its paragraph (`EXTRA_OPEN_PARAGRAPH`;
where no line can be read, `eveTalk`'s answer as before), and 問蓮寶 takes the line to 蓮寶 as a quote, as 今日一則's 問
does (`EXTRA_ASK_WORDS`, `ArticleLink`), so the model speaks of it only once the user asks.
