# Website assets

For 蓮寶's page (the APK download). Drawn as the app's own
small pictures are: Lifebear's stickers, thin dark-brown line, flat soft colour, clear ground.
The sheet they were cut from is kept in `~/Downloads/蓮寶圖片/網站圖示與治癒小物十六張.png`.

## Mark

蓮寶 itself, written by hand with a brush: a round head in one turn of the brush that runs dry as it closes and its
one curl of hair, no face drawn, rising out of a lotus of two petals (蓮花化生), in one colour, 敦煌石青 (#2F5E80, the
page's `--shiqing`), on white. The strokes are drawn by `tools/icons/brush.py` through `python3 -I tools/icons/mark.py`,
which also writes the mark into each page's bar (`fill: currentColor`, beside 蓮寶 in 楷書: LXGW WenKai TC from Google
Fonts, `text=` only those two characters), and the app's icon, themed icon and notification mark.

- `favicon.svg`: for every modern browser; 石青, lighter in dark mode.
- `favicon-16.png`, `favicon-32.png`: older browsers, clear ground:
  `java tools/art/Mark.java mark site/assets/favicon-32.png 32` (from the project's root).
- `apple-touch-icon.png` (180), `icon-192.png`, `icon-512.png`: home-screen icons, the app's own icon (the mark in
  石青 on white, to the edge; the device rounds it): `java tools/art/Mark.java tile site/assets/icon-512.png 512`.

```html
<link rel="icon" href="assets/favicon.svg" type="image/svg+xml">
<link rel="icon" href="assets/favicon-32.png" sizes="32x32">
<link rel="apple-touch-icon" href="assets/apple-touch-icon.png">
```

## Pictures (`icons/`, 256 px, clear ground)

What the page says, one picture each:

| File | Stands for |
|---|---|
| `icon-lotus-chat` | 蓮寶, the assistant |
| `icon-journal` | 手帳 |
| `icon-mala` | 功課, recitation counts |
| `icon-sutra` | 閱讀, the scriptures |
| `icon-app` | the download |
| `icon-privacy` | what stays on the phone |
| `icon-giving` | what is given (drawn for 帳目; the page does not use it for now) |
| `icon-contact` | writing to us |

Healing small things, for section ends, empty places and quiet corners:
`item-tea`, `item-plant`, `item-candle`, `item-incense`, `item-lantern`, `item-moon`,
`item-sunrise`, `item-bell`.

Show them small (48–96 px), on white or the dark ground, with no card around them.

## 敦煌極簡 (`art/`)

Drawn in ChatGPT in the stickers' hand, with the murals' colours softened. Sheets are kept in
`~/Downloads/蓮寶圖片/`: `網站首圖-敦煌書桌.png` and `網站敦煌裝飾五件.png`.

- `hero.jpg`: the desk (phone, sutra, mala, tea) under a 飛天 ribbon; its left half is empty for the
  title. Its paper is #F6F0E4, so it stays a card in dark mode.
- `divider.png`: 卷草 with a lotus at its heart, between sections.
- `zaojing.png`: the 藻井 lotus, faint behind 蓮寶 at the download.
- `cloud.png`, `ribbon.png`: quiet corners on wide screens.

The ornaments were drawn on #808080 (so their cream fills survive) and lifted onto transparency with
`java tools/art/Pieces.java <sheet.png> <out-prefix>`.

`lotus/`: 蓮寶 as the app draws it, by `tools/art/launcher.sh`: `lotus-bust.png` (120 px, the bust in
its white round place, beside its words) and `lotus-palms.png` (396 px, the whole child on its flower, palms
together, at the download).
