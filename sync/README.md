# Sync's sealing

Why and what is in `docs/SYNC.md`; the service's side in `server/README.md` (Accounts and sync). This folder is the
format every device seals with, so that a phone and a browser open each other's rows:

- `seal.ts`: the reference, WebCrypto only; the web app will use it as it is.
- `vectors/seal.json`: fixed inputs and their outputs, written by `vectors/make.ts` from the reference. The app's
  `org.foyue.lotus.sync.Seal` is held to the same bytes by `SealTest` (the file is on the JVM tests' classpath).
- `seal.test.ts`: the reference against the vectors, and what must not open.
- `device.ts`: a second device on the command line for checking sync end to end against the service run on this machine
  (`wrangler dev`): signs in by login key, opens the vault with the password, lists every row opened, puts or deletes one.
  How in `docs/SYNC.md` (在這台電腦上對一遍); never pointed at the real service or someone else's account.

```sh
node --experimental-strip-types --test sync/seal.test.ts
node --experimental-strip-types sync/vectors/make.ts   # only when the format changes on purpose, with its version
```

## Version 1

**Keys.** `master = PBKDF2-HMAC-SHA256(NFC(password) as UTF-8, salt, iterations, 32)`, with the account's salt (16
bytes, hex) and iterations (600,000) from `/v1/account/prelogin`. From it, by HKDF-SHA256 with no salt (32 zero bytes)
and the info in UTF-8, 32 bytes each: `lotus/login` (sent to sign in, as 64 hex) and `lotus/wrap` (seals the data key;
never sent). The data key is 32 random bytes made by the first device; from it `lotus/row`, `lotus/slot`, `lotus/file`
and `lotus/file-id`, and its name `keyId` = the first 22 characters of base64url(HMAC-SHA256(data key, "lotus/key-id")).

**Sealing** is AES-256-GCM, written `nonce (12) || ciphertext || tag (16)`, with a random nonce.

**The data key** is sealed with the wrap key, AAD `lotus/wrap/v1` (`wrap`), and with the recovery key, AAD
`lotus/rwrap/v1` (`rwrap`), both base64url without padding. The recovery code is 20 random bytes in Crockford's base32,
32 characters shown as eight groups of four; read back in any case, ignoring spaces and dashes, O as 0, I and L as 1.
The recovery key is HKDF(code bytes, `lotus/recovery`).

**A row** is named in the vault by its slot, base64url(HMAC-SHA256(slot key, table + U+001F + key)), 43 characters,
where a composite key's parts are joined by U+001F in the order of `SyncSchema.TABLES`. Its blob is base64url of
`0x01 || seal(row key, [how] || payload, AAD "lotus/row/v1|" + slot)`: `how` 0 is the payload as it is, 1 is raw
DEFLATE (no zlib header) of it. The payload is the row's JSON in UTF-8: `{"t": table, "k": key, "r": {column: value}}`,
values as SQLite holds them (text, integer, real, null), or `{"t", "k", "d": true}` for a row deleted.

**A file** is named by `hex(HMAC-SHA256(file-id key, its bytes))`, so the same photo is kept once. Sealed, it is
`0x01 || log2 || prefix (7 random bytes)`, then its bytes in chunks of 2^log2 (16 in use: 64 KiB), each sealed with the
file key, AAD `"lotus/file/v1|" + id`, nonce `prefix || chunk index (4 bytes, big-endian) || 1 for the last chunk, else
0`, written without the nonce. An empty file is one empty last chunk. A file cut short or with chunks moved does not open.

**Settings** the account's devices share travel as rows of a table no database has, `setting`, keyed by the setting's
name (`counter.phrases`, `assistant.main_thread`…, the list in `Settings.SHARED`): `{"t": "setting", "k": name, "r":
{"v": value}}`, the value tagged with its kind, one of `{"s": text}`, `{"b": bool}`, `{"i": int}`, `{"l": long}`,
`{"f": float}`; a setting taken away is a deletion.

**Files' rows** are rows of another table no database has, `file`, one to a file, keyed by where the file lives:
`photo/<record>/<name>`, `attachment/<message>/<name>`, `book/<book>` (a book of the user's own, `mine-` and 8 hex):
`{"t": "file", "k": key, "r": {"id": the file's id, "size": its bytes as they are}}`, or a deletion when it is gone. A
row is sent only once its sealed file is in the vault, so a device that sees the row can fetch the file; a device takes
a key's file only into a place of that kind (a name a backup would take), and only while what it belongs to is there. A
file no row names any more is deleted from the vault by the device that sent the last row naming it.

**Clocks.** Each row sent carries an HLC, `13 digits of ms-6 digits of counter-16 hex of device`, its milliseconds the
moment the change was made on the device (not when it was sent), and always later than every clock that device has
written or seen. The vault keeps the later of two versions of a slot; a device keeps a change it has not sent yet when it
was made after the vault's version, and otherwise takes the vault's.

