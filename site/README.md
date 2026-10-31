# 蓮寶's website

A static page (no build): `index.html` for the APK download. Pictures and favicons are in `assets/`
(see its README).

Laid out as Kelivo's site is (bar, a picture with the title in its empty half, what it does, the
assistant at work, the books, your data, download), dressed 敦煌極簡 in Lifebear's hand: ink on warm
paper, the murals' mineral colours (石青, 石綠, 朱砂, 土黃) only in the pictures and a few small marks.

Preview: `python3 -m http.server 5591 --bind 127.0.0.1` in this folder.

## Data, changed without touching the page

- `release.json`: `{ version, url, size (bytes), sha256 }`. While `url` is null the button reads
  即將開放下載 and does nothing.

## Not on the site (yet)

- 帳目公開 (a page of income, costs and what was given, `docs/ACCOUNTS.md`) was built and then taken
  off on 2026-10-31: it is the owner's own arrangement for later, not something to publish now.
  Nothing on the page points to giving, and nothing should: it is not used to sell.

