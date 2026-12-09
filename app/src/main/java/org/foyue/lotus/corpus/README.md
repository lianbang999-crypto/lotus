# corpus — the scripture database

> One module of Lotus V2 (蓮寶). What the app stands for, how it is built and run, and the rules
> no module may break are in `AGENTS.md` at the root of the repository.

`corpus/` scripture DB (framework SQLite): the APK's books plus the packs the user downloaded
(`BookPacks`: index and packs from `server/`, checked by size and SHA-256, merged by `CorpusStore.addPack`
and merged again after every app update). Nothing but packs writes to it. A book the user adds from a .txt,
.epub or Word .docx of their own (`OwnBookParser`, `Docx`; an EPUB href is a path, so a plus in it is a plus and not a space,
and one line standing before a text's first heading is left out only where it reads like a name, not where it ends as a sentence does)
is made into a pack on the phone, in the `mine` collection (我的書); it leaves
the phone only in the backup file the user exports, is never deleted when a schema change stops it merging, and the assistant's search leaves it out. Original text, existing vernacular
and anything AI-generated are always kept apart; AI output never enters this DB. The shelf opens with 白話精選, 600問,
嘉言錄 (`WENCHAO_FIRST`, sorted before the rest so no pack's sort moves); 嘉言錄 leaves out the 東林佛號 score that lost its
notation and a reading-list note without its list (`LEFT_OUT`). A long article's topics (釋普通疑惑's 論理事 … 論預防灾祸, glued
to the end of the paragraph before in the source) are a table of their own, `subhead`, so the paragraphs keep the source's
numbering that marks and citations hold; packs given out before it lack it, and `CorpusStore` reads it only where it is.
The reader sets each over its paragraph and the 目錄 and a book's page list them under the article, opening at their place.
