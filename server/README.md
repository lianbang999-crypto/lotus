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
  streams back unchanged. `PRICE_SCRIPTURE` credits a question, from the same wallet as 蓮寶's; the wenchao key's own daily
  limit (`limit` in its `API_KEYS`) must be above what all users ask.
- `POST /v1/ask/daan` (Bearer token) → foyue.org's 問法 (`/api/ask`, through the service binding `FOYUE` to its Worker
  `bojingtai`): only `q` (300 characters) and the last six turns of `history` go on, with the user's address so foyue.org
  limits each person as before; the event stream comes back unchanged, at `PRICE_SCRIPTURE` a question.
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
