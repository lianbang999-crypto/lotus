# share — posters and links

> One module of Lotus V2 (蓮寶). What the app stands for, how it is built and run, and the rules
> no module may break are in `AGENTS.md` at the root of the repository.

`share/` posters (docs/SHARE.md; the user, 11-27: 「app和內容二維碼的海報分享方案」): a passage (the reader's 分享, a
selection or a paragraph's sheet), 今日一則 (its share mark beside 問), a book (its page's bar), a series of 聽 (its page and
the player), an answer (分享為圖片, which replaced `AnswerPicture`) and 蓮寶 itself (設定 › 分享蓮寶) are each drawn as a
poster (`Poster.kt`: 1080 px wide, at least 3:4, on the app's own paper, always light; the app's own 蓮寶 awake with the
flower open, `LotusOnPoster`, covers, record labels and tab marks; at its foot the 石青 mark and a QR code) shown in
`PosterSheet` (laid out at its own density and recorded into a `GraphicsLayer` as it is drawn, so the picture is what is
seen) with 分享圖片, 存到相簿 (MediaStore, Android 10 on, no permission), 分享文字 where there are words, and 複製連結;
nothing ever asks to share, counts it or rewards it, and the journal, diaries, the 功過格, counts, 關於我 and
conversations never go on one. `QrCode` is our own (byte mode, versions 1–10, the smallest at M raised to a stronger
level that still fits; `QrCodeTest` against the standard's tables, `tools/share/qr_check.swift` reading each back with
macOS's Vision). `ShareLinks` (`ShareLinksTest`) makes and reads the one kind of link: `lotus.foyue.org/s?a=…&p=…`,
`?b=…`, `?l=…&r=…` (蓮寶 itself `/?from=poster`), naming only what was shared; an answer's poster and a book of the
user's own lead to 蓮寶 alone. The app takes `https://lotus.foyue.org/s` (`autoVerify`, the site's
`.well-known/assetlinks.json` with the release key `D2:29:…`) and `lotus://s?…` (the site's 在蓮寶裡打開), opening the
article, book (下載經書 when it is not on the phone) or series (`LotusRoot`, `openShared`). The site's `s.html`/`s.js`
reads the article (原文/對照/白話, the shared paragraph lit at the top), a book's contents or a series' recordings
(played there from foyue.org, the catalog through the service, whose only door for the site is
`/v1/listen/catalog`, `server/src/origins.ts`), from `site/texts/` (`site/texts.mjs`, generated from the corpus,
never in the repository, run before the site is deployed); inside WeChat and the like it says how to open the page in
the browser, as there no app opens and nothing downloads (the home page's download says so too).
