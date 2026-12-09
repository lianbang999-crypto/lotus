# feature/home — the 蓮寶 tab

> One module of Lotus V2 (蓮寶). What the app stands for, how it is built and run, and the rules
> no module may break are in `AGENTS.md` at the root of the repository.

`feature/<name>/` one package per feature: screen + ViewModel together. The 蓮寶 tab (`feature/home`) is the
main conversation: `ChatScreen(main = true)` on the thread kept in `Settings.mainThread`, and each day is a new page: the page's own items
(蓮寶, 今日一則, today's one line) stand above today's words, with every earlier day folded to one line above them (`TalkPages.kt`: its short date and the first thing the user said, on the phone; a tap opens it in place; the last seven days stand day by day and anything older gathers to one line a month, `timeChain`, which a tap opens to its days, so a year is about twenty lines; a talk still going on at midnight is not cut, and nothing is deleted or summarised). A book agent's one conversation folds the same way, its last day left open. Other threads are side chats. 今日一則 walks a hand-chosen list, `assets/daily/passages.txt` (each passage once before any comes again; delete a line and it is gone; the words are read from the book, and a line the book no longer holds gives way to the next). Today's line (`TodayLine`) holds only what is there, so no 0 聲 before the first recitation and nothing on an empty day; one thing opens where it lives, more unfold into rows. The empty page's first sentence follows today (holy day, fast day if 齋日提醒 is on, open to-dos, events), worked out on the phone.
