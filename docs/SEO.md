# 蓮寶 App：商店搜尋與 AI 搜尋

目標是讓想念佛計數、讀印光大師文鈔或聽大安法師講經的人，找到正確的蓮寶 App 和官方下載入口。Android 應用程式 ID 為 `org.foyue.lotus`；官網為 `https://lotus.foyue.org/`。2026-11-29 已確認 Google Play 仍在封閉測試。本輪公開入口只有官網 APK，不加入 Play 商店連結或測試邀請；四語商店文案留待公開上架。

## 已備好

- Google Play：`play/listing/` 內四個語系的標題、短描述和長描述。繁中為原稿，`python3 -I tools/release/play_listing.py` 生成香港繁中和簡中；美式英文另寫。商店第一屏建議依序用真實 App 畫面呈現「念佛計數」「閱讀原文」「聽經選集」；海報可做社群入口，不替代商店畫面。
- 官網：首頁明示 App 用途、官方網址及 Android 支援範圍；`/guide` 是不用執行 JavaScript 就能讀到的使用指南。搜尋與分享資料指向正式 URL。Sitemap 只列代表性公開頁面，不列管理、付款回跳或帶參數的分享頁。保留舊海報及其 QR 路徑。首頁常見問題依原安裝管道解釋如何更新；價格頁區分官網人民幣表和 Play 當地價。更新說明不等於跨管道覆蓋更新已通過驗收；價格說明不等於 Play 已開放安裝或付款。
- 沒有加入假評分、關鍵字堆疊、訓練爬蟲專用規則或新追蹤。Google 對 AI 搜尋[不要求專用標記](https://developers.google.com/search/docs/appearance/ai-features)；不要把結構化資料視為上榜保證。

## 發布驗收

1. 先核對現行官網的部署版本。在乾淨發布區只帶入 SEO 改動，別把本機其他的收費、結帳或 App 變更一併發布；依 `site/README.md` 讓分享資料隨站部署。價格頁另核對各包的官網實際付款方式再發布；維持原有計價、積分數和條款。
2. 發布後確認首頁、指南、robots 和 sitemap 的 HTTP 狀態與內容。首頁 UTM 與 `/index.html` 應歸到首頁正式 URL；`/guide.html` 應轉向 `/guide`。手機測官方下載取到實際版本；掃兩張現有海報，不改 QR，分別確認收聽及下載路徑。另分別從首頁及指南用測試用的 `utm_source` 進入，確認最後 APK URL 的 `from` 正確（只檢查連結，不下載測試 APK 污染數字）。
   - 若以官網 APK 為入口，對照公開版本資訊確認 APK 的大小與 SHA-256，再查檔內有非空的 `assets/corpus/corpus.db`。在全新離線測試環境開一部內建淨土經典；另用有測試記錄的環境驗證覆蓋更新。簽章及雜湊通過不代表經書有打包。
3. Play 公開後，用未登入的瀏覽器及目標地區裝置核對 `https://play.google.com/store/apps/details?id=org.foyue.lotus` 的商店名稱、地區與是否可安裝，再把網址加到官網下載區，更新首頁常見問題及價格頁的「封閉測試」字樣；付款仍另行驗收。商店頁以實際公開版本的功能為準，改編輯稿不等於已送審或上架。
4. 用已驗證的 Google Search Console 網站資源提交 sitemap、檢查首頁與指南。記錄發布前／後 28 天的搜尋曝光與點擊，拆開「蓮寶／莲宝」品牌詞及「念佛計數／念佛计数 App」「印光大師文鈔 App」「大安法師講經 App」等非品牌意圖。Play 公開後第一週先記基準：用 Statistics／Exports 的 Store listing acquisitions 看從商店頁完成安裝的人數；看首次安裝時，按報表可用的維度另分新用戶與回流用戶。Unique user Install Clicks 只是按了安裝，CTR 還包含開啟或預先註冊，兩者只用於診斷商店頁。觀察發現途徑時，品牌詞看 Google Play search，並一併讀可能包含通用類別搜尋的 Google Play explore。官網 APK 請求數獨立列示，不算成完成安裝。[Google Play 指標定義](https://support.google.com/googleplay/android-developer/answer/9859173?hl=en-EN)
5. GEO 重複檢查固定查詢（例如「蓮寶 APK 到哪裡下載」「蓮寶 App 可以做什麼」「不用登入的 Android 念佛計數 App」「大安法師四十八大願在哪裡聽」），記錄日期、語言、引到哪個網址，以及是否把付費問答、下載渠道或原文和 AI 解說混為一談。AI 回答會變動；一次結果不是排名。

### Play 商店截圖驗收

先在 Play Console 預覽 zh-TW、zh-HK、zh-CN、en-US 四個語系的前四張手機圖，確定是否用了預設語系圖。只補缺少或已不符合新版的圖。台灣、香港畫面用詞適用時可共用繁中；簡中與英文各截一組。英文圖應該讓人看到真實的英文介面，也保留中文經文、講題與講者資訊，不用翻譯覆蓋書裡的字。

從準備上架的版本在拋棄式模擬器用測試資料截圖，不用內測使用者資料。依序呈現「念珠或木魚計數」、「印光文鈔原文」、「阿彌陀佛四十八大願選集」、「手帳」。手機圖以 1080 × 1920 的 9:16 直式實際畫面為目標，JPEG 或無透明背景 PNG，每張不超過 8 MB；不拉伸、不用海報代替介面。提交前在四語預覽重新確認裁切、順序和可讀性。這是手機圖，不替代平板或摺疊機另有要求的素材。[Google Play 語系圖回退](https://support.google.com/googleplay/android-developer/answer/9844778?hl=en) · [手機預覽素材規格](https://support.google.com/googleplay/android-developer/answer/9866151?hl=en-en)

### 官網 APK 首輪推廣

- 先確認新版官網和公開 APK 都可用，再推廣。淨土法音首頁已經有蓮寶橫幅，先驗證它通往官網。首輪素材優先用官網既有實機短片；介紹可從「念佛計數、讀印光文鈔、聽大安法師講經」切入，標明 Android 8.0 以上與官網 APK，不放 Play 內測入口。
- 如獲准在微信發布，使用完整網址 `https://lotus.foyue.org/?from=wechat_launch#download`。另從實際微信對話用一個 `from=qa_launch` 連結做 Android 煙霧測試：在外部瀏覽器打開後確認查詢參數仍在，檢查按鈕指向正式 APK。只在測試裝置做一次下載，核對版本與 SHA-256，再打開 App；若微信移除參數，文案保留可複製的完整網址，不將該渠道的計數當成完整數據。
- 管理頁的來源報表計的是 APK 下載請求，不代表完成安裝。將 `qa_launch` 與正式來源分開看；整體安裝數另列，不用兩者相除當作單一渠道的轉化率。
