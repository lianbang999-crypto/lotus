# sync — encrypted sync

> One module of Lotus V2 (蓮寶). What the app stands for, how it is built and run, and the rules
> no module may break are in `AGENTS.md` at the root of the repository.

The one switch, what is sealed, how two phones' changes are settled and how the files follow are written
once, with the reasons, in [docs/SYNC.md](../../../../../../../../docs/SYNC.md). What the phone keeps and
what sync's own tables hold is in [`data/`](../data/README.md)'s README; the sealing every device shares,
the browser's half of it included, is [`sync/seal.ts`](../../../../../../../../sync/README.md) at the root
of the repository, and `sync/vectors/seal.json` holds this module to it.

`SyncEngine` pulls and then sends, through `Vault`; `Hlc` stamps a change when it is made, so the later
change stands and not the later sync; `Seal.kt` is the sealing; `SyncRows.kt` the schema's rows;
`SyncFiles.kt` and `Shelves.kt` the photos, the attached files and the books of the user's own.
