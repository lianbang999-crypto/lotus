# 敦煌小日子 · 手帳貼紙

2026-11-02 設計素材，一套 20 張，依手帳托盤每頁 10 張安排為「花與雲」「器物與日常」。

美術以敦煌意象作原創日常化設計：朱砂、石綠、石青、赭黃、米白；簡潔手繪輪廓與米白模切邊。借鑑 Lifebear 貼紙在月曆小格中的使用尺度。圖案是設計演繹，沒有文物復原或經典圖像考據的主張。

## 成品

- `individual/`：20 張獨立的 192×192 RGBA PNG，透明背景。名稱與順序見 `manifest.json`。
- `source/sheet.png`：選用的完成版原圖，1402×1122，灰底 5 欄×4 行。
- `source/sheet-v1.png`、`source/sheet-v2.png`：保留的兩輪設計過程。
- `preview/overview.png`：20 張圖案及中文名稱總覽。
- `preview/size-check.png`：16／24／44px 的淺、深底預覽。
- `preview/gpt-web.jpg`：指定 GPT 網頁內的完成版截圖。
- `prompt.txt`：送入 GPT 網頁的完整設計要求。
- `verification.json`：逐張檔案、尺寸、透明度、邊界與雜湊檢查。
- `dunhuang-stickers-pack.zip`：完成版原圖、20 張素材、清單、提示詞、預覽與驗證記錄。

## 生成與切圖

生成途徑依使用者指定，使用右側已登入的 [ChatGPT 網頁版對話](https://chatgpt.com/c/6ae85887-ef58-83ea-a309-f8cad52806c3)。完成版為該回覆的「產生的圖片 3」。網頁端先完成整套，再精簡日輪、燈盞、流蘇與內部紋樣，最後統一灰底；本地保留下載原圖。

本地使用既有 `tools/art/Slice.java` 去除灰底並切開，原始檔保持不變。每張依自己的可見範圍置中並留白，輸出 192px，最後按 `manifest.json` 改名。App 的現有貼紙註冊表與資料庫維持原有版本；這份交付是可供接入的設計素材。

```sh
/Users/lianbang/Downloads/baolian-toolchain/amazon-corretto-21.jdk/Contents/Home/bin/java \
  -Djava.awt.headless=true \
  design/dunhuang-stickers-20261102/ExportPreview.java \
  design/dunhuang-stickers-20261102
```

## 已驗證範圍

在 macOS 以 Java ImageIO 獨立讀取切圖結果：恰好 20 張；全部 192×192；全部有真正 alpha=0 與 alpha=255 像素；可見範圍非空且不碰四邊。切圖前後 `source/sheet.png` 的 SHA-256 一致，見 `source.sha256`。

逐張目視總覽與小尺寸預覽：題材、名稱一一對應，沒有錯切、主體裁斷或可見灰色方底；44px 全部可辨，24px 保留主要輪廓。16px 時，卷草、藻井花、琴弦與駱駝腳部的細節會合併，適合作裝飾。像素預覽使用字面上的 px，Android dp 的實際像素數依螢幕密度而定。

本次是 PNG 素材及桌面排版驗證，尚無本套新素材的 App 原生渲染或真機測試。本地參考資料為 2026-10-15 留下的 Lifebear 模擬器截圖（`reference/lifebear-tray.png`）；本次另確認 `baolian-api35` 模擬器裝有 `jp.co.lifebear`，沒有把安裝清單當作貼紙視覺驗證。

驗證只觀察本設計目錄的最終檔案與工作區狀態；不涵蓋網路傳輸、全域快取或程序暫存檔。素材 ZIP 不包含 Lifebear 參考截圖。
