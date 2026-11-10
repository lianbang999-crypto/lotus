# lotus-v2-api — 蓮寶's model proxy

A Cloudflare Worker at `https://lotus-api.foyue.org`. The app uses it when the user has no model key of
their own; the project's keys live only here. Models are SiliconFlow's (`UPSTREAM`, `MODEL`, `MEMORY_MODEL` in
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
  needs a key of their own. Only `messages` (user and assistant text, last six) and `articleId` go on; the ndjson answer
  streams back unchanged. `DAILY_SCRIPTURE` questions per install per day, counted apart from 蓮寶's. 大安 (foyue.org) is
  open and the app asks it directly.
- `POST /v1/web/search` (Bearer token) → Bocha with the project's `SEARCH_KEY`: only `query`, `freshness` and a count
  go out; `PRICE_SEARCH` credits a search, paid back when Bocha fails. `POST /v1/web/read` reads one public page
  (http(s), no private or cloud addresses, checked on every redirect, at most 2 MB) and returns its text only;
  free, `DAILY_READS` per install per day.
- `GET /v1/books/index.json` (which also lists scripture agents beyond those the app ships with) and `GET /v1/books/<id>-<version>.db.gz`: the book packs from
  `tools/corpus/make_packs.py`, in R2 bucket `lotus-v2-books`. Public; a pack's name carries its version, so it
  is cached as immutable. Publish with `sh scripts/publish-books.sh ../build/books` (packs first, index last).
- `GET /v1/app/release.json` and `GET /v1/app/lotus-<version>.apk`: the APK the site gives out and the file
  naming the newest one, read by the site's button and the app's updater; in the same bucket under `app/`. Public,
  the APK cached as immutable. Publish with `sh tools/release/publish-app.sh` from the repository root.

Nothing the user says is stored: only install id, day, a hash of the question and its round count, kept 31 days
by the Durable Object `Quota` (SQLite). Days turn over at midnight UTC+8.

```sh
npm test                                         # the pure rules, under node
npx wrangler@4.45.0 deploy
npx wrangler@4.45.0 secret put MODEL_KEY         # the project's key at UPSTREAM; type it yourself
npx wrangler@4.45.0 secret put SEARCH_KEY        # the project's Bocha key
npx wrangler@4.45.0 secret put ADMIN_SECRET      # issues codes, reads GET /v1/admin/report
npx wrangler@4.45.0 secret put DEVICE_SECRET     # any long random string; changing it signs every install out
npx wrangler@4.45.0 secret put WENCHAO_KEY       # a key from the 文鈔 service's API_KEYS; type it yourself
```

Until `DEVICE_SECRET` and `MODEL_KEY` (or the older `SILICONFLOW_KEY`) are set, chat requests get 503 `not_ready`; `/v1/ask` needs `DEVICE_SECRET` and `WENCHAO_KEY`.

## Shop

Credit packs are sold through Stripe Checkout. Set `STRIPE_SECRET` (the secret key) and `STRIPE_WEBHOOK_SECRET`
(the signing secret of a webhook endpoint pointed at `https://lotus-api.foyue.org/v1/stripe/webhook`, event
`checkout.session.completed`) with `wrangler secret put`; until both are set `/v1/shop` says it is not open.
`SHOP_YUAN` lists the packs in 元 (default `10,30,100`), each at `CREDITS_PER_YUAN`. `SITE` is where Stripe's page
returns (`/paid` on it; default https://lotus.foyue.org). A paid session is counted once (`purchases`), however
often Stripe sends it. Refunds are made in Stripe's dashboard; also send `charge.refunded` to the webhook, and the share of the pack refunded is taken back from what is left, once. `SHOP_ITEMS` lists what credits are exchanged for (default `lotus`, at `PRICE_LOTUS`), paid only from bought credits.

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
