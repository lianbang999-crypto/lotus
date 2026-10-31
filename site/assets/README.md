# Website assets

For 蓮寶's page (the APK download). Drawn as the app's own
small pictures are: Lifebear's stickers, thin dark-brown line, flat soft colour, clear ground.
The sheet they were cut from is kept in `~/Downloads/蓮寶圖片/網站圖示與治癒小物十六張.png`.

## Mark

The lotus in one line of ink, the launcher's (`LotusIcons.LOTUS_LINE`).

- `favicon.svg`: for every modern browser; turns light in dark mode.
- `favicon-16.png`, `favicon-32.png`: older browsers, clear ground.
- `apple-touch-icon.png` (180), `icon-192.png`, `icon-512.png`: home-screen icons on white.

The PNGs are drawn by `java tools/art/Mark.java <out.png> <size> [ground]`.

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

`lotus/`: 蓮寶's poses from the app (`lotus_*.png`), 384 px.
