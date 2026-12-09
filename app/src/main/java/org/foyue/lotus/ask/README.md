# ask — the scripture agents

> One module of Lotus V2 (蓮寶). What the app stands for, how it is built and run, and the rules
> no module may break are in `AGENTS.md` at the root of the repository.

`ask/` the scripture agents. Only 蓮寶 has a face; a book agent's face is its set's book from the shelf with its name on the slip (`BookCover`, `coverOf` its first collection), named after the book (印光法師文鈔, 大安法師文庫). They are listed in the side panel under 蓮寶, a row each with the name alone, as a list of bots, everyone in the same round 40dp place so the names line up (蓮寶 as a bust filling it, a book standing whole in it, never cut to the circle); in a chat's bar a book stands whole in the same 92dp white round place as 蓮寶's, its name in a pill lapping the place's foot, and the words start clear of both (`topClear`) (`BookRow`; more than five fold behind 全部, `shownBooks`), and a book agent never calls for attention (no dots, no counts, no last words, no message first). It is one conversation (`ChatViewModel.finding`; the older threads stay among the side chats), opened from its row there, a book's page (問這部書), a passage (問這一段) or 今日一則, never switched to inside a chat. All the agents there are today are free to add; a question costs what a question costs. An answer stands in
a soft grey bubble on the left (`AnswerBubble`, at most 88% wide), the user's words in a grey pill on the right (at most 80%), both 22dp round as Muse's; a quote in it is set as scripture
(reading face, a rule, source line) only when `AnswerFormat.sourceOf` finds its words in the cited paragraph itself —
the paragraph as the book on the phone has it, 白話 and all, read when the answer is shown and never stored
(`CorpusStore.passageText`, `Citation.passage`), since a search excerpt is forty characters with ellipses and checking
against that alone left all but the shortest quotes unset; a passage quoted inside a sentence, 「so」, is set the same
way and leads to its source, and anything unfound reads as plain words. A mark naming no source is not drawn at all,
in the words, the copy or the picture. That the answer is AI's is said once, under the newest answer, with copy, 朗讀 and 存成筆記 there only, a card of its own and all, as the words are the AI's whether or not it asked for something at the end of them, though not while a lookup of that turn is still running, as more words come under it (`turnEnd`); any earlier answer has them in its long-press menu, which also holds 回報 (Google Play asks it of AI's words): the answer's words and a line of the user's go to the project as a problem, said before it is sent, never shown in 蓮友園地. 重試 is on the newest answer alone, as asking again takes the thread up where it stands. The user's own newest line can be put right (修改 in its long-press menu, `editableLine`): it goes back into the box with its passage and copies of what it brought, one line over the box says the answer will be written again, and sent it and everything after it go (`ChatDao.deleteFrom`); not while an answer is written or a lookup runs, and not once a card of that turn was kept, as the record would stand beside a new one. What is left unsent in a box stays on the phone (`ChatDrafts`, a conversation's line each, the latest 20, never in a backup). An answer being begun after a lookup says what it reads (段落, 網頁, 手帳; `MessageUi.after`); a web address written out in an answer opens the page; a line still at work turns an `InkRing`, one brush turn left open, not Material's spinner. The composer's end is one button, as Muse's: the microphone while there is nothing to send or while it listens, the ink arrow once there is, the stop square while 蓮寶 works — while an answer is written and while a lookup of it runs, as a message sent meanwhile is not taken (`AssistantEngine.started`); should a send land in that very moment all the same, the engine says it took nothing and the words go back to the box rather than being dropped. Stopped, what was at work is left as it stands and not as something still coming: a greeting the small model was answering is kept 停止, not 生成中, and a lookup the stop cut off is marked as interrupted at the next 重試 (`settleStoppedSteps`), which is offered under those words, as half an answer needs a way on.
Answers are NotebookLM-like: the articles the answer itself points at fold under 「依 N 篇原文」 (one row to a passage,
counted by article, never by what was merely looked up: that would say the answer rests on more than it does; shown
under the answer that ends the turn, `turnEnds`, cards or no cards, never under a step along the way), and an
answer with sources can be kept as a reading note linked to the first passage it points at (存成筆記). A source's card
shows that paragraph's 文言 from the phone, whole, as 印光大師 answers in 文言 and the 白話 stands beside it in the
reader: 打開原文 opens it 文白對照 for that one opening (`Route.Reader(paired = true)`), the mode kept in 設定
untouched. A citation keeps the id its service knows the article by (`Citation.ref`), so a source from a book that was
not on the phone is found once the book is downloaded — looked up again as its card is opened (`ChatViewModel.recheck`),
and the card then follows what the lookup finds. Only the newest `MOST_PASSAGES` citations of a conversation are read
from the books, and an earlier day reads its own as it is unfolded. An answer kept as a note (存成筆記) ends with the line a
shared picture carries, so what the AI put together never reads as the user's own words or as the text itself. Every source tool numbers what it found on from what the turn already found (`TurnSources`, in the engine's
`carryOut`, marks in a relayed answer moved with it), so one 蓮寶 turn that searches the books and then the web never
gives two sources the same [n] and a mark never opens the wrong one; a book agent's own citation check is carried
through its tool outcome, so 蓮寶 says it too, and a page read with `read_page` is a source of its own. A search
excerpt is forty characters, enough to find a passage and not to quote it, so `read_passage` reads a passage of the
books on the phone whole (`MAX_PASSAGES` paragraphs, `PASSAGE_CHARS` in all, a book of the user's own left out as it
is left out of the search), for 蓮寶 to read out or quote word for word; each paragraph it read is a source of its
own. It came with `Prompt.VERSION` 2, so an older app is never told of a tool it cannot call. 文鈔 is asked through the project's
service (`/v1/ask/wenchao`, which holds the wenchao key), never with a key of the user's own; 大安 through the service too (`/v1/ask/daan`), or foyue.org directly when the service has no such door.
蓮寶 asks one master's book a question, never both (the user, 11-29, for speed): the one the user names, else 大安 for
how to practise day to day and 文鈔 for 倫常因果 and the teaching's ground, 大安 when unsure (`oneBook` in the
service's words); a second `ask_scripture` in the same question is held back by the engine (`oncePerQuestion`,
`AssistantEngine.once`, the web's `once`), one that came back an error not counting. What it says of the Dharma is never out of context (the user, 11-29: 「言要有出處，而且不能斷章取義」; the service's 請教經典): the book's own answer is a summary and never put in quotes, a quote only after `read_passage` has read its whole paragraph, who it was said to and on what, its conditions whole (最好 never made 一定), advice to one person never made a rule for all, nothing stitched from two places, one quote fewer rather than half a sentence; and the user may talk a point of the Dharma through with it, a layer at a time, every point on a source.
The registry: `AgentRegistry` is the one list of who answers (蓮寶, 文鈔, 大安, plus any the
book index lists from `tools/corpus/agents.json`); the prompt, `ask_scripture`, the reader and the menus follow it.
A thread stores the agent's id, so an id never changes (蓮寶's stays "baolian").
What a book is told of the talk before the question is whole exchanges (`AskHistory`): both books keep only the
last six messages they are sent (the service's `scriptureBody`/`daanBody`, and foyue.org's and wenchao's own
`slice(-6)`), so a slot spent on an answer whose question they cannot see is wasted and read out of context —
taking the last five or six as they came began the history on an answer as often as not. So it is a question with
the answer it was given, newest first, beginning at a question, at most `EXCHANGES` of them, each message cut as
the services cut it (`MESSAGE_CHARS`) and the whole window within `ALL_CHARS`; 文鈔 counts the question among its six,
so it holds two exchanges where 大安, whose history is a field of its own, holds three, with an earlier turn's [n] marks
taken out of the answers (numbers that now name nothing invite more of them). A question with no answer in the
thread (one that failed) is left out whole, and the service cuts anything older to the same shape. Carrying more
of a conversation than this needs foyue.org and wenchao.foyue.org themselves to keep more; nothing here can raise
it. 蓮寶's own `ask_scripture` asks with no history, on the web as on the phone.
