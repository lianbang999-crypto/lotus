# feature/settings — 設定, 意見回饋 and 蓮友園地

> One module of Lotus V2 (蓮寶). What the app stands for, how it is built and run, and the rules
> no module may break are in `AGENTS.md` at the root of the repository.

What 蓮寶 knows of the user is one switch, 設定 › 蓮寶助手 › 讓蓮寶了解我 (`Settings.knowsMe`, on unless turned off, the
user 2026-12-09): with it on, every kind of record is 蓮寶's to read and it keeps 關於我 itself; turned off, it reads
nothing of the user's and remembers nothing. There is one line of words under it in 設定 and nothing anywhere else —
no card, no prompt, nothing asking the user to turn it on. It replaced the switch that used to sit on every diary and
反省 page and 關於我's 由蓮寶整理. 關於我 (`AboutMeScreen`) stays as it was: the user writes, edits and deletes, and what
蓮寶 kept is marked with its date. The consent for 錄音轉文字 is a separate switch, since sending audio to a third
party is a different act. Below it, 離線聽寫 (`VoicePackRow`; docs/VOICE-OFFLINE.md) offers the voice model the phone
may be given, shaped as 下載經書 is: how big it is, a download, a stop while it comes, how much it takes up and a
delete that asks first. It is free (voice is a feature the app already has, not a value-added service), nothing
says it is better than what the phone does, and it is not a second privacy switch — 蓮寶 has only `knowsMe`.
With it on the phone a recording is made into words there and is never sent, so it asks nothing of 錄音轉文字.

設定 › 顯示 holds the one choice over letters: 語言 (跟隨系統 · 繁體中文 · 简体中文 · English, `core/AppLocale`), which
settles the interface, the script every passage is read in and the language 蓮寶 falls back to (docs/LANGUAGE.md); the
row for it on the settings list shows which one is in force. 經文繁簡 and 介面語言 were two rows here until 2026-12-09
and are gone: one choice, and nothing to set twice. Below Android 13 choosing recreates the page at once.

Feedback: 設定 › 意見回饋 (`FeedbackPage`: 許願, 建議, 問題 or 其他, the words, a contact if the user likes, and plainly what goes
with it, the version, Android's and the phone's model) posts to the service's `/v1/feedback`, as the site's
community.html does (feedback.html now leads there). 蓮友園地 (the user, 11-14: 「可以查看，像個社區」): a writer may open their words
(`公開到蓮友園地`, on by default for a wish or a thought, off for a problem); only the words and kind are ever shown, under
蓮友 and four letters (`whoOf`), and only once the project has read them on the site's `admin.html` (ADMIN_SECRET kept in that
browser only), which shows, hides, answers and marks where each stands (收到了, 在做, 做好了 with its version, 暫時不做). A
contact, the phone or a log never leaves the project, and nothing written before 11-14 is shown. 我也想要 (我也遇到 for a
problem) is one per phone or browser (`x-lotus-client`, a random id the site keeps), a count with no ranking of anyone
(`/v1/community`, `/v1/community/want`, `/v1/admin/community`). 設定 › 意見回饋 opens the 園地 from its first row. When the app closed by itself, `core/CrashNote` keeps the trace on the phone, with nothing said on the 蓮寶
page (the user, 11-21); 意見回饋 offers the record attached, seen first and switched off at will. During the beta the crash itself has already gone by itself (`CrashNote.unsent`, `/v1/crash`).
