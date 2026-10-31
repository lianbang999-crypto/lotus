# 蓮寶's website

A static page (no build): `index.html` for the APK download, `ledger.html` for the public ledger
(`docs/ACCOUNTS.md`, 盈餘的去處). Pictures and favicons are in `assets/` (see its README).

Preview: `python3 -m http.server 5591 --bind 127.0.0.1` in this folder.

## Data, changed without touching the pages

- `release.json`: `{ version, url, size (bytes), sha256 }`. While `url` is null the button reads
  即將開放下載 and does nothing.
- `ledger.json`: `{ currency, periods: [{ period, income, costs: [{ name, amount }],
  given: [{ to, amount, receipt }] }] }`, newest first. Empty, the page says there is no income yet.
  Numbers only, as received and paid; no words of praise, and nothing on the download page
  points to the giving (it is not used to sell).
