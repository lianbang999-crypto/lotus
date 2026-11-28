# 蓮寶's website

Static pages (no build): `index.html` for the APK download, with 常見問題; `feedback.html`, a form that posts to the
service's `/v1/feedback`; `pricing.html` (what is free, the daily credits, what each thing costs and the packs, as in `docs/PRICING.md`; Waffo asks that prices be shown before sign-up; change both together); `privacy.html` and `terms.html` (Stripe asks for both, and for the refund terms in the latter);
`paid.html`, where the payment page returns; `community.html`, 蓮友園地 (what writers chose to show, once read, with our answers,
and the form; `community.js` also fills the home page's few wishes); `admin.html`, the project's page for reading, showing and
answering them (noindex; the ADMIN_SECRET stays in that browser); `s.html` (with `s.js`), what a poster's QR code opens
(docs/SHARE.md): an article, a book's contents or a series' recordings, with 在蓮寶裡打開 and 下載, its words from `texts/`,
which `node --experimental-sqlite site/texts.mjs` writes from the corpus before every deploy (never in the repository);
`.well-known/assetlinks.json` lets Android open those links in 蓮寶. `feedback.html` only leads to the form. Pictures and favicons are in `assets/`
(see its README). The film on the home page (720×1280) is made from `tools/promo`'s film by
`swift tools/promo/web.swift <film.mp4> <dir>`, which writes it and its poster: the poster goes to `assets/film/`, the film
to R2 (`lotus-v2-books/film/`, `npx wrangler@4.45.0 r2 object put ... --remote`), served by the API at `/v1/film/` in parts,
as Safari plays a video no other way and a Worker's static assets answer only whole.

Laid out as Kelivo's site is (bar, a picture with the title in its empty half, what it does, the
assistant at work, the books, your data, download), dressed 敦煌極簡 in Lifebear's hand: ink on warm
paper, the murals' mineral colours (石青, 石綠, 朱砂, 土黃) only in the pictures and a few small marks.

Preview: `python3 -m http.server 5591 --bind 127.0.0.1` in this folder.

## Data, changed without touching the page

- The download button reads `https://lotus-api.foyue.org/v1/app/release.json`, the same file the
  app's updater reads: `{ versionCode, version, url, size (bytes), sha256, minSdk }`. The APK and
  that file live in R2 (`lotus-v2-books`, under `app/`), served by the API worker, since a Worker's
  static assets stop at 25 MiB. `tools/release/publish-app.sh` builds, signs and uploads both, the
  APK first. While the file is missing the button reads 即將開放下載 and does nothing.

## Not on the site (yet)

- 帳目公開 (a page of income, costs and what was given, `docs/ACCOUNTS.md`) was built and then taken
  off on 2026-10-31: it is the owner's own arrangement for later, not something to publish now.
  Nothing on the page points to giving, and nothing should: it is not used to sell.

