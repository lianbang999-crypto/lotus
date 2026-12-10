# feature/reader — the reader

> One module of Lotus V2 (蓮寶). What the app stands for, how it is built and run, and the rules
> no module may break are in `AGENTS.md` at the root of the repository.

`feature/reader/` the reader. A tap on the text hides or shows its bars; a double tap or long press selects a
sentence (`Selector`, `Passage`; it is kept through a turn of the phone, `intsOf`/`spanOf` in `rememberSaveable`, as a mode
changed is the only thing that lets it go), each answered by the phone's own touch feedback as the system's selection
answers it, handles (the start's knob above its line, the end's below its own, so neither sits on a line it does not mark) stretch it a character at a time with a tick as each is crossed and the phone's own glass stands over
the line being moved (`Modifier.glass`, `Selector.dragging`, nothing where the phone is too old for one), and a bar at the foot, which scrolls where a
narrow phone with large type cannot hold it, offers 劃線, 筆記,
問, 朗讀, 複製, 分享 (a few passages stand in the 白話 column alone; copying and sharing send the words that are there). A 劃線 is a reading note with no words, its place (source offsets) in `Record.data`
(`PassageMark`), found again by its words if the text is revised. 註釋 terms are marked in the text and open in a
card. `ReadAloud` reads a whole article sentence by sentence, app-wide so it runs on into the next article with the
screen off; never counted as recitation. A book's 劃線與筆記 open from its page and export as text. A bookmark (the ribbon in the
reader's bar, on the paragraph at the top of the page) is kept in settings, not as a record (`Bookmark`, `toggled`), and listed
first in the book's 劃線與筆記. Searching the corpus shows 篇名 and 段落 apart, titles taking at most a third of the page's room
(`CorpusStore.search`'s `titleLimit`), so a word that names hundreds of articles still shows the passages it stands in.
The bar holds the article's own title, which opens the book's 目錄 in place (`ContentsSheet`: the article open on its own
ground and brought to the top with the row above it for company, a part's name counting as a row of its own,
`contentsRow`; a ribbon on each article that holds a bookmark, as the ribbon means nothing else anywhere; under its head
a box that narrows the rows to a word of the title or of the part it stands under, 繁體 and 簡體 alike
(`foldedContents`, `filterContents`), since 大安法師問答 holds 820 rows and 600問 621 and neither is read by scrolling;
at its head 搜尋 and, once there is something marked, 劃線與筆記, the book's own `BookNotesSheet` opened without leaving
the page, each row going to its passage), then 朗讀, the bookmark and Aa: the bar is all icons so that a long title is read whole,
and 原文/對照/白話 stands in Aa's sheet with 字號 and 字體, where what is on the page belongs (only where there is 白話, and
not in 讀誦). The page is set as a printed book sets
Chinese (`ReaderType.kt`): 禁則處理 through `LineBreak.Paragraph`, so no 。or 」 ever begins a line, and body text to both
edges (`TextAlign.Justify`), headings and 偈 by `LineBreak.Heading`; line and paragraph gaps are reckoned in sp, so they
grow with the phone's own font scale. Aa's sheet holds the size (two fingers on the page do the same, `pinchFont`, a step
to each pinch of an eighth, the size said once in a quiet line), 字體 (`ReaderFont`: 宋 and 黑 are the phone's own two
families; 楷 only where the phone carries one, looked for once by name, `ReadingFaces.kaiName`, and where it has none the
choice stands there and says so rather than being quietly set in 宋), 墨色 (`ReaderInk`: 濃, 淡, 褐), 底色 (`ReaderPaper`:
白紙, 米黃紙, 夜 — dark whatever the phone's own theme says, as reading at night is the reader's choice and not the
system's), margin (`ReaderMargin`: 窄 中 寬), line spacing, and the page as it will read (繁簡 is no choice of the reader's: it follows 設定 › 顯示 › 語言, and a book the user added themselves keeps its own letters). `ReaderTheme` paints the
whole reader, its bars and sheets with it, in the chosen paper and ink (`LocalReadingInks`, `LocalReadingFace`, `onPaper`
so a 目錄 or an Aa sheet stands on the reader's own paper and not the app's white, while what floats over the text —
the selection bar, a 註釋 card, 朗讀's bar, a quiet word — is lifted off it towards the light, with a hairline round it,
since on a 夜 page a shadow falls on nothing and a pill of the paper's own colour leaves its icons bare among the
words; a chosen chip and a hairline are washes of that paper too, as the app's pale grey read as a white patch laid on
米黃) and turns the system bars' marks over on a dark page, giving them back to the app's own light or dark only once the last reading page is gone (`reading`). Finding words in the article one is in is `FindBar` with `findInArticle`: what
is shown is searched, 繁體 and 簡體 alike (`fold`, character by character so every offset still points where it did), every
place pale and the one the page is on clear, the arrows walking them. The progress hairline is counted in characters
(`ReadingLength`, `readingProgress`), only those the mode shows, so a page through one long letter moves evenly. What was just done is one quiet line
at the foot that goes by itself (`ReaderWord`), never a system Toast. 朗讀's bar holds 暫停/繼續 and the pace (`ReadRates`,
0.8–1.5×, kept in `Settings.speakRate` and given to the `Speaker` for every reading, not only the one it was changed on):
the phone's voice cannot truly pause, so taking it up again begins the sentence it was on — a line heard twice, never a
line lost. 讀誦 (from Aa's sheet, or a 淨土五經 book's page, `Route.Reader(recite = true)`)
shows the original alone at its own size (`ReaderSettings.reciteSize`, up to `MAX_RECITE`, so reciting large leaves every
other page as it was), the text from under the clock with the bars away, the screen kept on and no selection: a tap on the right or left third or a
volume key turns a page, the middle brings the bars; its end offers 回向 (`VowSheet`) and, only when the article finishes
one of the user's own 功課 counted in 遍 (`recitedPractice`), 記一遍 through `RecitationCounter`, tapped, never by itself; it
says the 遍 is counted only once the write is kept (`reciteAndWait`), and a failed write leaves the word to tap again.
The shelf opens with where one is in each of the last few books read (one row a book, three at most), and is a bookshelf: books stand face out on planks, by set, as many to a plank as the width and font scale allow
(`ShelfRow`). A book is one drawn thread-bound cover (`BookCover`; `book_*.png`, one colour a set, made from one ChatGPT
master by `tools/art/Books.java`), its title written down the slip by code (`slipColumns`), never in the picture, so any title
is right. The shelf holds only the books on the phone; every other book waits on 下載經書 (`LibraryScreen`, icon
`BookDownload`), one entry at the shelf's end, where the reader chooses what to take and can remove it again.
