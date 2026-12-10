# lotus-v2-api — 蓮寶's model proxy

A Cloudflare Worker at `https://lotus-api.foyue.org`. Every question goes through it — there is no key of
the user's own any more (2026-12-08) — and the project's keys live only here. Models are SiliconFlow's (`UPSTREAM`, `MODEL`, `MEMORY_MODEL` in
`wrangler.toml`, key `MODEL_KEY`); web search is Bocha's (key `SEARCH_KEY`).

- `POST /v1/install` → `{ token }`, signed with `DEVICE_SECRET`. At most `INSTALLS_PER_IP` new installs per
  network address per day (the address is stored only as a salted hash).
- `POST /v1/chat/completions` (Bearer token) → the model service, streamed through, answering with `MODEL` and no thinking pass. One user question counts once
  however many tool rounds it takes (up to `MAX_ROUNDS`); `DAILY_QUESTIONS` per install per day,
  `GLOBAL_DAILY_QUESTIONS` across everyone. The model is narrowed to `MODELS` in `src/rules.ts` and answers are
  capped at 2048 tokens.
  `X-Lotus-Purpose: memory` (keeping 關於我, `DAILY_MEMORY`) and `chat` (greetings and thanks, `DAILY_SMALL_TALK`)
  go to `MEMORY_MODEL`, free, each within its own daily allowance.
- `GET /v1/models`, `GET /v1/quota` (Bearer token).
- `POST /v1/ask/wenchao` (Bearer token) → `https://wenchao.foyue.org/api/ai` with the project's `WENCHAO_KEY`, so no user
  needs a key of their own. Only `messages` (user and assistant text, last six, begun at a question) and `articleId` go on; the ndjson answer
  streams back unchanged. `PRICE_SCRIPTURE` credits a question, from the same wallet as 蓮寶's; the wenchao key's own daily
  limit (`limit` in its `API_KEYS`) must be above what all users ask.
- `POST /v1/ask/daan` (Bearer token) → foyue.org's 問法 (`/api/ask`, through the service binding `FOYUE` to its Worker
  `bojingtai`): only `q` (300 characters) and the last six turns of `history`, begun at a question, go on, with the user's address so foyue.org
  limits each person as before; the event stream comes back unchanged, at `PRICE_SCRIPTURE` a question.
- `POST /v1/web/search` (Bearer token) → Bocha with the project's `SEARCH_KEY`: only `query`, `freshness` and a count
  go out; `PRICE_SEARCH` credits a search, paid back when Bocha fails. `POST /v1/web/read` reads one public page
  (http(s), no private or cloud addresses, checked on every redirect, at most 2 MB) and returns its text only;
  free, `DAILY_READS` per install per day.
- `GET /v1/books/index.json` (which also lists scripture agents beyond those the app ships with) and `GET /v1/books/<id>-<version>.db.gz`: the book packs from
  `tools/corpus/make_packs.py`, in R2 bucket `lotus-v2-books`. Public; a pack's name carries its version, so it
  is cached as immutable. Publish with `sh scripts/publish-books.sh ../build/books` (packs first, index last).
- `GET /v1/voice/voice.json` and `GET /v1/voice/<id>-<hash>.(onnx|tokens).gz`: the voice model the phone may be
  given, so that a recording is made into words on the phone (docs/VOICE-OFFLINE.md), from
  `tools/voice/make_voice_pack.py`, under `voice/` in the same bucket. Public and immutable for the same reasons:
  a file's name carries the hash of what is inside it. Publish with `sh scripts/publish-voice.sh ../build/voice`
  (the files first, `voice.json` last).
- `GET /v1/app/release.json` and `GET /v1/app/lotus-<version>.apk`: the APK the site gives out and the file
  naming the newest one, read by the site's button and the app's updater; in the same bucket under `app/`. Public,
  the APK cached as immutable. Publish with `sh tools/release/publish-app.sh` from the repository root.

Nothing the user says is stored: only install id, day, a hash of the question and its round count, kept 31 days
by the Durable Object `Quota` (SQLite). Days turn over at midnight UTC+8.

```sh
npm test                                         # the rules, and Quota and Vault on node's SQLite
npx wrangler@4.45.0 r2 bucket create lotus-v2-vault   # once, before the first deploy with sync
npx wrangler@4.45.0 deploy
npx wrangler@4.45.0 secret put MODEL_KEY         # the project's key at UPSTREAM; type it yourself
npx wrangler@4.45.0 secret put SEARCH_KEY        # the project's Bocha key
npx wrangler@4.45.0 secret put ADMIN_SECRET      # issues codes, reads GET /v1/admin/report
npx wrangler@4.45.0 secret put DEVICE_SECRET     # any long random string; changing it signs every install out
npx wrangler@4.45.0 secret put WENCHAO_KEY       # a key from the 文鈔 service's API_KEYS; type it yourself
```

Until `DEVICE_SECRET` and `MODEL_KEY` (or the older `SILICONFLOW_KEY`) are set, chat requests get 503 `not_ready`; `/v1/ask` needs `DEVICE_SECRET` and `WENCHAO_KEY`.

## Accounts and sync

Accounts are in `docs/ACCOUNTS.md`, sync in `docs/SYNC.md`. Every call below carries the install token; those of an
account also `x-lotus-account: <session>`.

**Login keys.** A newer app never sends the password. It asks `POST /v1/account/prelogin {login}` for the account's
`kdf` (`{name: "pbkdf2-sha256", iterations, salt}`; a name with no account gets a stand-in, the same each time),
makes the master key on the phone, and sends a key derived from it (`key`, 64 hex) to `register` (with the `kdf` it
chose), `login`, `password/change` (`oldKey`, `key`, `kdf`, and `wrap` while a vault is sealed with the present
password, else 409 `needs_wrap`) and `password/reset` (`key`, `kdf`, and `wrap` when the phone holds the data key).
The service hashes the key as it hashed passwords; the account's `kdf` column says it is on login keys
(`account.keyed`). An account from before answers prelogin `{legacy: true}`; the app then signs in with the password
once more along with its new `key` and `kdf`, and the account moves on (`upgradeLogin`, other sessions kept). An older
app sending a password to an account on login keys is told 426 `update_app`. The password's strength is checked on
the phone, as the service no longer sees it; older apps' plain `password` still works on accounts from before.

**The vault.** One Durable Object `Vault` per account (`vault:<user>`) keeps the latest sealed version of each row:
`changes(seq, slot, hlc, deleted, blob, pack)`. The slot is an HMAC the service cannot reverse; the HLC is plain so the
service keeps the later of two versions as the devices would. The data key, sealed with the password's key (`wrap`,
`wrapKdf` naming which password) and with the recovery code (`rwrap`), is kept in Quota's `vault_keys` with the account,
so a new password and its sealing change in one write. Only an account on login keys may have one (409 `update_login`).

- `GET /v1/vault` → `{keyed, kdf, keys: {wrap, rwrap, keyId, wrapKdf, current} | null, schema, usage, limits}`.
  `current` false: sealed with an earlier password (one set by email), opened by the recovery code or a device
  holding the key.
- `POST /v1/vault/keys {wrap, rwrap, keyId}` makes it; a second device that made one at the same time gets 409 `taken`
  and the first's keys. `{wrap, keyId, replaces, rwrap?}` seals the same key again, naming the sealing it replaces
  (409 `changed` when another device got there first). A new key means `DELETE /v1/vault` first.
- `POST /v1/vault/push {id, schema, key, changes: [{slot, hlc, deleted?, blob}]}`: one device transaction (at most 500
  rows, 4 MB). Each row stands only if its clock is later; the rest come back in `stale`. Done once by its `id`. 409
  `update_app` when the vault has seen a newer database (`schema`), `clock` when a clock runs a day ahead, `key_changed`
  when `key` is not the vault's `keyId`.
- `GET /v1/vault/pull?after=<seq>&limit=&key=` → `{changes: [{seq, slot, hlc, deleted, blob}], next, more, schema, reset}`,
  always whole packs. Deletions are let go of after 180 days; a device behind that gets `reset` and starts from 0,
  dropping what it had sent that the vault no longer holds.
- `PUT|GET|DELETE /v1/vault/file/<id>` (64 hex): sealed files in R2 `lotus-v2-vault` under `v/<user>/<id>`, at most
  64 MiB each and `VAULT_FILE_BYTES` (5 GiB) an account; PUT needs `content-length` and `x-lotus-key: <keyId>`, and a
  file already there is not sent again (`there`).
- `DELETE /v1/vault` empties it: files a thousand at a time (202 `{done: false}` until none is left; ask again), then
  the rows and the keys. Devices that had pulled from it get `reset`.

The project's numbers (`/v1/admin/stats`) gain `vaults`, `vaultChars` and `vaultFileBytes`: how many and how much in
all, never whose.

## Shop

Credit packs are sold through **Waffo Pancake** (a merchant of record: Alipay and WeChat Pay for CNY), preferred once it is set,
or else Stripe Checkout. For Waffo, create one one-time product in its dashboard (digital goods, a CNY price; each pack
replaces that price with its own through `priceSnapshot`), and point a production webhook at
`https://lotus-api.foyue.org/v1/waffo/webhook` with the events `order.completed` and `refund.succeeded`; then

```sh
npx wrangler@4.45.0 secret put WAFFO_MERCHANT_ID   # MER_…
npx wrangler@4.45.0 secret put WAFFO_PRIVATE_KEY   # the PKCS#8 private key (MIIEv…), pasted yourself, never into a file
npx wrangler@4.45.0 secret put WAFFO_PRODUCT_ID    # PROD_…
```

Requests are signed with that key (`waffoHeaders`); a webhook is believed only with Waffo's key for its mode
(`waffoSigned`; the SDK's copies are built in, `WAFFO_WEBHOOK_KEY` takes the dashboard's if it changes). A test-mode
event adds nothing. An order counts once (`waffo:<orderId>`), its credits are the pack's own, read from the pack id
in its metadata, and each refund is counted once by its id (`refunds`), the credits it paid for taken back from what is left.

Stripe, the fallback: Set `STRIPE_SECRET` (the secret key) and `STRIPE_WEBHOOK_SECRET`
(the signing secret of a webhook endpoint pointed at `https://lotus-api.foyue.org/v1/stripe/webhook`, event
`checkout.session.completed`) with `wrangler secret put`; until both are set `/v1/shop` says it is not open.
`SHOP_YUAN` lists the packs in 元 (default `6,30,100,300`), each at `CREDITS_PER_YUAN`; one under 10 元 (`WECHAT_ONLY_BELOW`) is paid by WeChat Pay alone (`includePaymentMethods`), and is not sold while Stripe takes the payments. `SITE` is where Stripe's page
returns (`/paid` on it; default https://lotus.foyue.org). A paid session is counted once (`purchases`), however
often Stripe sends it. Refunds are made in Stripe's dashboard; also send `charge.refunded` to the webhook, and the share of the pack refunded is taken back from what is left, once. `SHOP_ITEMS` lists what credits are exchanged for (default: `lotus` at `PRICE_LOTUS`; the 放生池's sets of fish, `POND_GOODS`, are no longer sold, and what each cost is given back once on the owner's next `/v1/pond`, noted `pond_set_refund`), paid from any credits, those given today first: credits are one kind everywhere. The pond's places are never sold. `POST /v1/pond` `{ops: [{id, kind, n?, look?}]}` keeps the 放生池 per owner (the account, or the install without one) and answers with its state, how each op went and the prices: `pail` and `feed` take one of the day's three free (then one bought), `released` adds `n` (at most 20 an op) toward the places, and `buy_pail` (`PRICE_POND_PAIL`, 5) or `buy_food` (`PRICE_POND_FOOD`, 1) buy one more, kept until used; `buy_fish` with a `look` buys one creature at its own price (`POND_FISH_PRICES`, returned as `prices.fish`), which waits in `waiting` (five at most, else `full`) until `take_fish` takes it into the pail. The day is China's (UTC+8); each op is done once by its id however often it is sent, so a retry never pays twice.

## Feedback

`POST /v1/feedback` takes `{ kind: "bug" | "idea" | "other", text, contact?, version?, os?, device?, log? }` from the
app (with its install token) or the site (lotus.foyue.org, allowed by CORS); `FEEDBACK_PER_DAY` messages an address
a day (default 20). Each is kept in the Quota object; set `FEEDBACK_TO` (a var or secret, the project's mailbox) and
a note of each goes there through Resend, its reply-to the sender's email when they left one. Read and mark them:

```sh
curl -s https://lotus-api.foyue.org/v1/admin/feedback -H "authorization: Bearer $ADMIN_SECRET"          # not done
curl -s "https://lotus-api.foyue.org/v1/admin/feedback?all=1" -H "authorization: Bearer $ADMIN_SECRET"
curl -s -X POST https://lotus-api.foyue.org/v1/admin/feedback/done -H "authorization: Bearer $ADMIN_SECRET" -d '{"id":1}'
```

## The whole module in one paragraph

This is the paragraph the repository's `AGENTS.md` points at: enough to work out whether this
module is the one a task touches, without reading the rest of this file.

`server/` the project's model proxy (Cloudflare Worker `lotus-v2-api` at lotus-api.foyue.org): holds the
SiliconFlow key, signs an install token, counts a daily allowance per question. The project's numbers (the
site's `admin.html`, its first tab 數據, `/v1/admin/stats`, ADMIN_SECRET; by day, week, month or year, `unit`, the sums kept
past the rows' pruning by `Quota.rollup` in `daily` and `period_phones`): new installs, APK
downloads begun (`downloads`), installs that came by a day with the app's version (`seen`, `x-lotus-version`, sent to
the service's host alone; kept 31 days), questions, credits, payments, accounts, the pond, feedback, and the beta's usage
reports (Insight, in `core/`'s README); never anyone's words. `assistant/LotusService`
is its client. With the credits actually gone, 去商店 stands under the refused answer and in the line above the box
(`ChatViewModel.outOfCredits`), and nowhere else, as running low is no reason to mention buying. The model service's
own per-minute limit is not that: it is the project's own ceiling, counted over every install together, so one question
of 蓮寶's rounds can meet it through no fault of the user's. The service asks once more after a breath
(`UPSTREAM_AGAIN_MS`), and if the minute is still full it refuses as `upstream_busy` in its own words, never passing on
the provider's English `rpm limit exceeded`; the credits are paid back as for any unanswered question, and the app shows
重試, not the shop (`quotaRefusal`, `UPSTREAM_BUSY`), as the shop there would be asking the user to pay for our own
busy minute. What a question
takes is never written on the screen (12-08): the credits are shown as one total, and 「還可以問 N 題」 says what is
left, never a price. See `server/README.md`. An account is optional
(`assistant/Accounts`, 設定 › 帳號; docs/ACCOUNTS.md): a phone or email and a password, so credits follow the
person; its session is a secret (never in a backup) that `AccountSession` adds to every request to the service,
renewed by the service while it is used. What the service answers stands under the button that asked (`AccountPart`),
which says 請稍候… while the password is stretched; passwords have an eye and are named for the phone's password
manager; signing out is asked once; a code's button waits the service's minute. Wrong passwords are counted per name
and install, so a stranger cannot lock the owner's phone out (`Quota.mayTryPassword`). The account can be deleted at
the page's foot with its password (`Accounts.delete`, `/v1/account/delete`): the service drops it, its credits, pond
and vault; the phone's data stays and sync here is let go (`SyncEngine.accountGone`). Another account signing in on a phone whose sync
was another's stops sync there and sends nothing (`SyncStopped.OtherAccount`, by `SyncMemo.names`, kept when sync
stops); turning it on again first says that this phone's data would go into this account (`heldForAnother`).
The password never leaves the phone (login keys): `Accounts` asks `/v1/account/prelogin` for the account's salt,
stretches the password on the phone (`Seal.masterKey`, 600,000 rounds, refusing fewer whoever says so), checks it there
(`PasswordRule`, the service's rule), sends the key it makes, and keeps the other key it makes (`SecretStore.SYNC_WRAP`)
to open sync without asking again; an account from before moves on at its next sign-in, and a service without prelogin
is signed in to as before. A new password, by the old one or by email, seals sync's data key with it when this phone
holds it or can open it. Encrypted sync (`docs/SYNC.md`, the user, 11-19; live since 0.3.0, 11-20; checked end to end against the service run
on this machine, a debug build pointed at it by `-PlotusService`, `sync/device.ts` the second device): one switch
in 設定 › 帳號 (`SyncSection`: a few plain lines first, the recovery code shown once with 我抄好了, what is wrong when
something is, 刪除服務上的那份 at its foot). `sync/SyncEngine` pulls, then sends, through `sync/Vault` (`ServiceVault`, the
service's one `Vault` Durable Object per account holding sealed rows it cannot open, the data key sealed in Quota's
`vault_keys`): each row the later of two by its clock (`Hlc`, stamped when the change was made, so the later change
stands, not the later sync; a change here not yet sent stands against an earlier one), a deletion passed on as one, a
child before its parent held until the parent comes, a sitting's count always the sum of its parts, the shared
settings (`Settings.SHARED`) as rows of a table `setting`, and a phone's own conversation with 蓮寶 joined to the
account's, nothing deleted. It runs at start, a few seconds after writes (`SyncDao.waiting`), every three minutes in
sight, on leaving and on a network coming back; it stops by itself, and says why, when the vault is deleted or begun
again elsewhere or a backup is restored here (`SyncDevice.restored`; turned on again, what was restored is sent as the
latest). Paused, changes go on being noted. Signing out keeps the data key (`SYNC_DATA`, never in a backup) so a new
password set by email can be sealed again from this phone. Files sync too (`sync/SyncFiles.kt`, `Shelves.kt`; 11-20): the photos of diaries and notes, as they are, the files attached in conversations and the books of the user's own, each sealed into the vault by what it holds (one photo on two pages is one file) and then one row of a table `file` naming it, so a row seen elsewhere always has its file; found by looking (size, time, then its id, against `files.json` in sync's folder, never in a backup) before each pull, the later of two changes standing; sent and fetched only on Wi-Fi unless 設定 › 帳號 says mobile data too (`Settings.syncFilesOnMobile`, this phone's own), a diary page being opened fetching its own on any network (`SyncEngine.fetchFor`); fetched only while its page or message is here, into `.part` and renamed once it opens to its id; a file deleted elsewhere is deleted here only as it was when last looked at, and nothing is deleted to make room; with the account's 5 GB used the words go on syncing and the line under the switch says so. The diary editor's save deletes only the photos taken off in it (`DiaryPhotos.keep(…, known)`), so one that came while it was open stays.
