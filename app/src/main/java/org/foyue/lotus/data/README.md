# data — the user's own records, settings and sync

> One module of Lotus V2 (蓮寶). What the app stands for, how it is built and run, and the rules
> no module may break are in `AGENTS.md` at the root of the repository.

`data/` the user's own data (Room `LotusDatabase`) and settings (DataStore). Everything the user
writes is a `Record` (type + date/time + content + tags + category + passage link; `aiReadable` is
still a column, so an older device's rows and the sync schema keep their shape, but nothing reads it
any more — 設定's one `knowsMe` decides what 蓮寶 may read, and `BEANS` keeps the 功過格 out of
`readable` by type, whatever that switch says (the user, 2026-12-09); an event may have an `endTime` on its day, or an `endDate` that makes it a stretch of whole days with no hour,
repeat or reminder; a to-do may be `undated`, on no day, only in 待辦, its `date` the day it was written; a repeating
item's skipped days are `RecordSkip` rows); recitation counts are not records and stay in `RecitationSession`, under the 功課's id (`practice`, version 13). Sync's tables (`data/Sync.kt`, version 12): `sync_outbox`, filled by
triggers on every synced table only while `sync_state.recording` is on (from sync's first turning on until its vault is gone), `sync_row`, `sync_state` (its `device` set at every open
from `SyncDevice`, a file no backup carries) and `recitation_part`; Room knows nothing of triggers, so `SyncSchema.install` makes any missing
ones at each open. The sealing every device shares is `sync/Seal.kt`, held to the browser's `sync/seal.ts` by `sync/vectors/seal.json`. A `Category` is the
user's own colour (修行 and 生活 seeded; any other the user makes; earlier unused defaults tidied once); removing one
leaves its records uncategorized. `Backups` writes all of it (database + settings + the books of the user's own + the files attached in conversations + the photos of diaries and notes, never keys) to one zip, keeps a
daily snapshot on the phone (no books or attached files: they are on the phone already, a restore never takes one away or writes over one, and the attached files a kept snapshot names are not cleared away, `attachmentsKept`) and one before every restore; a restore is staged and moved into place at the next start (`StagedRestore`: copied and checked beside the data, a mark, then renames; killed anywhere it finishes at the next start, failed it puts all back and is dropped), books merged in by building the corpus again. `Memory` rows are 關於我: short facts 蓮寶 keeps in mind (with each assistant request
at most 20: the user's requests of 蓮寶 first, then the few newest 近況 (`MemoryRank.CONCERNS_FIRST`), then those
sharing words with the question, `MemoryRank`, 繁簡 alike). A memory's `kind` is 身份, 近況, 做事方式, 表達風格 or
對蓮寶的要求 (`Memory.KINDS`); 近況 (`CONCERN`) is the one kind meant to pass, so it is written with the day it
turns on (「2026-12-15 到 21 參加佛七」, the two 關於我 prompts carrying today for that) and the weekly tidy drops it
once that day is by. As in Kelivo, `MemoryOrganizer` keeps them in the background:
every few questions it asks a small model once what the user's own words hold worth keeping (身份, 近況, 做事方式,
表達風格, 用戶指令), adds it and rewrites its own entries when they change; never from tool results, diaries or
quoted text, and never what the app already keeps (the journal, the counts, the 功過格). What it keeps is written so
that it can be acted on, and a fact said another way is not kept twice (`MemoryOrganizer.same`: one inside the
other, or seven tenths of the shorter one's words in the longer), a conflict going through `update` instead. A weekly
tidy-up merges and drops among 蓮寶's own entries (at most a fifth a pass). The user's own entries are never
rewritten. Every change is logged (`MemoryChange`, kept 30 days); 關於我 shows 蓮寶's recent ones, each with 復原.
設定 turns the background keeping off, and what is said while it is off is passed over, not read later. A 復原 is offered
only while that change is still the last word on its memory (`MemoryChange.stillStands`): once the user has put it right
themselves, taking the change back would undo their own words. When the user says 記住, `remember` still shows a card; 忘了 is `forget`, at once.
