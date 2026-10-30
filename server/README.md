# lotus-v2-api — 蓮寶's model proxy

A Cloudflare Worker at `https://lotus-api.foyue.org`. The app uses it when the user has no model key of
their own; the project's SiliconFlow key lives only here.

- `POST /v1/install` → `{ token }`, signed with `DEVICE_SECRET`. At most `INSTALLS_PER_IP` new installs per
  network address per day (the address is stored only as a salted hash).
- `POST /v1/chat/completions` (Bearer token) → SiliconFlow, streamed through. One user question counts once
  however many tool rounds it takes (up to `MAX_ROUNDS`); `DAILY_QUESTIONS` per install per day,
  `GLOBAL_DAILY_QUESTIONS` across everyone. The model is narrowed to `MODELS` in `src/rules.ts` and answers are
  capped at 2048 tokens.
- `GET /v1/models`, `GET /v1/quota` (Bearer token).
- `POST /v1/ask/wenchao` (Bearer token) → `https://wenchao.foyue.org/api/ai` with the project's `WENCHAO_KEY`, so no user
  needs a key of their own. Only `messages` (user and assistant text, last six) and `articleId` go on; the ndjson answer
  streams back unchanged. `DAILY_SCRIPTURE` questions per install per day, counted apart from 蓮寶's. 大安 (foyue.org) is
  open and the app asks it directly.
- `GET /v1/books/index.json` (which also lists scripture agents beyond those the app ships with) and `GET /v1/books/<id>-<version>.db.gz`: the book packs from
  `tools/corpus/make_packs.py`, in R2 bucket `lotus-v2-books`. Public; a pack's name carries its version, so it
  is cached as immutable. Publish with `sh scripts/publish-books.sh ../build/books` (packs first, index last).

Nothing the user says is stored: only install id, day, a hash of the question and its round count, kept 31 days
by the Durable Object `Quota` (SQLite). Days turn over at midnight UTC+8.

```sh
npm test                                         # the pure rules, under node
npx wrangler@4.45.0 deploy
npx wrangler@4.45.0 secret put SILICONFLOW_KEY   # the project's key; type it yourself
npx wrangler@4.45.0 secret put DEVICE_SECRET     # any long random string; changing it signs every install out
npx wrangler@4.45.0 secret put WENCHAO_KEY       # a key from the 文鈔 service's API_KEYS; type it yourself
```

Until `DEVICE_SECRET` and `SILICONFLOW_KEY` are set, chat requests get 503 `not_ready`; `/v1/ask` needs `DEVICE_SECRET` and `WENCHAO_KEY`.
