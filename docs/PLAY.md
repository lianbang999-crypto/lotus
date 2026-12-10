# 上架 Google Play

2026-11-26 起。蓮寶從此有兩個版本，程式是同一份：

| | 網站版（`site`） | Google Play 版（`play`） |
|---|---|---|
| 從哪裡來 | lotus.foyue.org 的 APK | Google Play |
| 誰更新 | App 自己（`update/Updates`，release.json） | Google Play；App 裡沒有下載安裝的程式，也沒有 `REQUEST_INSTALL_PACKAGES` |
| 積分怎麼買 | Waffo 的付款頁，在瀏覽器（支付寶、微信支付） | Google Play 結算（`store/PlayBilling`） |
| 主要給誰 | 中國大陸（沒有 Google Play） | 港澳台、海外華人 |
| 套件名 | `org.foyue.lotus` | 同一個 |

兩個版本是同一個 App：同一個套件名、同一串 `versionCode`、同一把簽名金鑰。所以從網站裝的人改從 Google Play 更新、
或反過來，資料都留著，不用解除安裝（「用戶的資料是神聖的」）。這要靠上架時把我們現有的金鑰交給 Play 簽署（見下面「簽名」）。

## 為什麼要分兩個版本

Google Play 的政策裡有三條直接碰到我們：

1. **App 不能自己更新自己**（裝置與網路濫用政策）：經 Play 發行的 App，只能經 Play 更新，也不能從別處下載可執行的程式。
   網站版的自動更新、`PackageInstaller`、`REQUEST_INSTALL_PACKAGES` 在 Play 版裡一行都沒有（放在 `app/src/site/`）。
2. **數位商品必須用 Play 結算**（付款政策）：積分是 App 裡的虛擬貨幣，在 Play 版只能經 Google Play 買，
   也不能在 App 裡指向別的付款方式。Play 版沒有 Waffo、沒有付款頁的連結。
   在別處買的積分（同一個帳號在網站版買的、兌換碼）在 Play 版照常能用：政策允許使用在 App 外取得的內容，只是不能在 App 裡引導去外面買。
3. **AI 生成內容要能在 App 裡回報**（AI 生成內容政策）：用了生成式 AI 的 App，要讓用戶不離開 App 就能回報冒犯或錯誤的內容。
   這一條兩個版本都做了：答案的長按選單裡多了「回報」（見下面）。

## 付款：Google Play 結算

### 商品

在 Play Console › 營利 › 應用程式內商品，建四個**消耗型**一次性商品。商品 ID 固定，積分數由服務決定（`PLAY_PRODUCTS`）：

| 商品 ID | 積分 | 對照人民幣同一比率（1 元 = 50 積分） |
|---|---|---|
| `credits_300` | 300 | ¥6 |
| `credits_1500` | 1,500 | ¥30 |
| `credits_5000` | 5,000 | ¥100 |
| `credits_15000` | 15,000 | ¥300 |

價格在 Console 裡定，App 只顯示 Play 給的價（`formattedPrice`，用買的人當地的幣別），不寫死。
定價照 `PRICING.md` 的原則：同樣的錢在哪裡都買到同樣的積分，Play 抽的 15% 我們自己吸收；四包同一個比率，沒有一包比較划算。
建議：以人民幣價照當天匯率換成美元作為預設價（例如 ¥30 ≈ US$4.25），四包嚴格成比例（0.85、4.25、14.17、42.50），
讓 Play 自動換算各地幣別；換算後各地的尾數會有一點不同，這是 Play 的取整，不是我們的折扣。價錢是你定，程式不用改。

### 流程

```
App（商店）               我們的服務                       Google
  │ GET /v1/shop?store=play  │
  │──────────────────────────▶│ 四個商品 ID、積分數、buyer（帳號的匿名代號）
  │ queryProductDetails ─────────────────────────────────────▶ 價錢
  │ launchBillingFlow(buyer) ────────────────────────────────▶ 付款畫面（Play 的）
  │◀───────────────────────────────────────────────── Purchase（token）
  │ POST /v1/play/purchase   │
  │ {product, token}         │ purchases.products.get ────────▶ 真的付了？誰付的？
  │──────────────────────────▶│ 以 orderId 加一次積分（同一筆只算一次）
  │                          │ purchases.products.consume ────▶
  │◀──────────── {state: "granted", credits}
  │（服務沒能消耗的話，App 自己 consume）
```

- **積分只由服務加**，而且只在服務自己向 Google 問過、確定付了之後。App 說的話不算數。
- **同一筆只算一次**：以 Play 的 `orderId` 為準（`play:<orderId>`），App 重送、網路斷了重試，都不會加兩次。
- **付款還在處理**（有些地方可以超商付現）：不加積分，商店說一句「付款還在處理，完成後會自動到帳」；完成後下次打開就到。
- **沒做完的一定會做完**：App 每次啟動、每次打開商店，都向 Play 問還有哪些已付、沒消耗的，送去服務（`PlayBilling.settle`）。
  App 被殺掉、網路斷了、服務一時連不上，下次都補上。Google 規定三天內不確認就自動退款，所以這一步不能省。
- **誰付的**：付款時帶上服務給的 `buyer`（帳號或這支手機代號的 HMAC，不是代號本身），服務核對 Google 說的
  `obfuscatedExternalAccountId`，不是這個人或這支手機的就不加。登入前買、登入後才補送的，兩個都認。
- **退款**：服務每天的排程向 Google 的 Voided Purchases API 問過去 30 天退了哪些，照網站版的規矩，
  從還沒用掉的、買來的積分裡扣回那一包，同一筆只扣一次；用掉的不追。
- **測試購買**（Console 裡的授權測試人員）照樣加積分，但金額記 0，不算進收入。

### 服務要設的

```sh
cd server
npx wrangler secret put PLAY_SERVICE_ACCOUNT   # 服務帳號的 JSON 金鑰（整個檔案的內容）
```

`wrangler.toml` 的 `[vars]` 已有 `PLAY_PACKAGE = "org.foyue.lotus"` 和 `PLAY_PRODUCTS`。沒設 `PLAY_SERVICE_ACCOUNT` 之前，
Play 版的商店說「還不能購買」，其他一切照常。

建服務帳號：Google Cloud Console › IAM › 服務帳號 › 建立，產生 JSON 金鑰；
在 Play Console › 使用者和權限 › 邀請這個服務帳號的 email，給這個 App「查看財務資料」和「管理訂單和訂閱」。
新邀請的服務帳號有時要一天左右才生效，期間 `purchases.products.get` 會回 401。

**部署順序**：先部署服務，再上傳 Play 版。

## 簽名

Play 要 AAB（App Bundle），由 Google 用「應用程式簽署金鑰」簽給用戶。建議：

1. **第一次上傳 AAB 之前**，先選好簽署金鑰：建立版本時（或 測試與發布 › 設定 › 應用程式完整性 › 應用程式簽署），
   不要用預設的「由 Google 產生」，選 **使用其他金鑰 › 從 Java KeyStore 匯出並上傳金鑰**。Console 會給兩個檔案：
   `pepk.jar` 和這個 App 專用的 `encryption_public_key.pem`。把它們交給有 `../keys/` 的那台電腦，用 PEPK 把現有的
   release 金鑰加密成一個 zip（只有 Google 解得開），再把 zip 上傳回 Console。
   這樣 Play 給用戶的 APK 和網站上的 APK 是同一把金鑰簽的，兩邊可以互相更新，資料都留著。
   一旦用 Google 產生的金鑰發過一版，就換不回我們這把了，所以這一步一定在第一次上傳之前。
   金鑰的憑證 SHA-256：`d2:29:9b:1d:8a:35:95:6a:63:0c:8e:07:11:7d:35:16:4b:a6:4c:9d:54:f2:e8:dc:e3:2c:44:4e:08:e0:5a:86`
   （CN=Lotus, O=foyue.org）；上傳後在「應用程式簽署」頁看到的應該是這一個。
   **已完成（2026-11-26）**：Console 先前已由 Google 產生了一把（`54:C5:…`），因為還沒有任何測試或正式版本，
   改成了我們這把；「應用程式簽署」頁的簽署金鑰和上傳金鑰現在都是 `D2:29:…`。之前上傳過的版本要重新上傳。
2. 上傳金鑰（upload key）：可以先用同一把；要分開的話，另建一把放在 `../keys/`，用 `LOTUS_UPLOAD_KEYSTORE` 指給建置。
3. 如果讓 Google 產生新的簽署金鑰：Play 版和網站版就成了兩把金鑰，同一支手機上不能互相覆蓋安裝，
   要先匯出備份、解除安裝、再裝另一個、匯入備份。不建議。

打包：

```sh
sh tools/release/build-play.sh     # 產生 build/release/lotus-<版本>.aab，簽好、核對過版本
```

Bundle 不按語言拆（`bundle { language { enableSplit = false } }`）：設定 › 顯示 › 語言 會在 App 跑的時候換語言
（docs/LANGUAGE.md），拆了的話它要的那一份資源可能還沒下載下來。三種介面的字串很小，整份帶著就好。

第一次要在 Play Console 手動上傳；以後也可以手動上傳，或再接 Play Developer API。
`versionCode` 和網站版共用一串，網站版和 Play 版發同一個版本時用同一個號碼。
第一個交給 Play 的是 0.3.4（versionCode 16，2026-11-26，換簽署金鑰前傳的，草稿捨棄後號碼不會還回來；再交的是 versionCode 17，同為 0.3.4）；0.3.5（versionCode 18，2026-11-27）網站版和 Play 版同時發，多了英文介面；網站上那時還是 0.3.3，下次發網站版就發 0.3.4 或更新的。

## 上架前的清單

### 帳號

- **個人開發者帳號**（2023-11-13 之後建立的）：要先跑**封閉測試**，至少 12 個測試人員、連續 14 天，才能申請正式發布。
  所以第一步是封閉測試軌道，內測的蓮友可以加進來。機構帳號（有 D-U-N-S 編號）不用。
- 付款資料（商家帳戶）要先設好，才能建應用程式內商品。

### 商店資訊（`play/listing/`）

- 名稱、簡短說明、完整說明：`play/listing/zh-TW/`（預設語言）；`en-US/` 是手寫的英文，說明清楚介面是英文、經書和回答是中文；`zh-HK/` 同字，`zh-CN/` 由
  `python3 -I tools/release/play_listing.py` 照介面的轉法生成。照十善寫：不誇大、不比較、不說最好；說明回答由 AI 生成、可能有錯。
- 圖示 512×512、主題圖片 1024×500、手機截圖至少兩張（建議 4–8 張）：截圖在拋棄式模擬器上截，不用 `lotus-api35`（內測資料）。

### 應用程式內容（Console › 政策 › 應用程式內容）

| 項目 | 填法 |
|---|---|
| 隱私權政策 | https://lotus.foyue.org/privacy.html |
| 帳號刪除 | App 內：設定 › 帳號 › 刪除帳號；網址：https://lotus.foyue.org/delete.html |
| 廣告 | 沒有廣告 |
| 應用程式存取權 | 所有功能不用登入就能用；帳號只為了積分跟著人走。審查不需要測試帳號 |
| 目標年齡層 | 16–17 歲、18 歲以上（不選 13 歲以下，不適用「家庭」政策） |
| 內容分級（IARC） | 有生成式 AI 對話；有應用程式內購買；沒有用戶之間的互動（蓮友園地在網站上，先審後登）；宗教內容 |
| 新聞、政府、金融、健康 | 都不是 |
| 前景服務 | 見下 |
| 精確鬧鐘 | 只用 `SCHEDULE_EXACT_ALARM`（手帳提醒、齋日提醒），不用 `USE_EXACT_ALARM`，不必申報 |

**前景服務**（Console 要每一種說明用途，可能要附一段錄影）：

- `mediaPlayback`（`ListenService`）：「聽」的錄音在螢幕關掉後繼續播；用戶自己按播放才開始，通知裡可停。
- `specialUse`（`TimedSitting`）：用戶在念佛計數頁自己設了定時（一炷香），螢幕關掉後到時仍要準時敲一聲引磬、結束這一座；
  通知顯示剩下的分鐘，停止、解鎖或回到頁面就結束。只在用戶開始定時的那一座期間存在。
  （若審查不接受 `specialUse`，退路是改用 `AlarmManager.setAlarmClock` 敲引磬、不留前景服務，但螢幕關著時通知裡就沒有剩下的分鐘。）

### 資料安全性表單（Data safety）

照 `privacy.html` 和 `docs/INSIGHT.md` 如實填。所有資料**傳輸時都加密**（HTTPS）；用戶**可以要求刪除**（帳號刪除）。
經我們的服務轉給模型服務（硅基流動等）回答，屬於「服務供應商代我們處理」，不算「分享」。

| 資料類型 | 收集？ | 用途 | 必要？ |
|---|---|---|---|
| 個人資訊 › 電子郵件地址、電話號碼 | 登入才有 | 帳號管理 | 選用 |
| 財務資訊 › 購買記錄 | 買積分才有 | 應用程式功能（積分） | 選用 |
| 訊息 › 其他應用程式內訊息（問蓮寶、問經書的話；附上的照片和檔案） | 送出時經過，不保存內容 | 應用程式功能 | 選用（不用 AI 就沒有） |
| 照片和影片 › 照片（附給蓮寶看的） | 經過，不保存 | 應用程式功能 | 選用 |
| 音訊 › 錄音（手機沒有語音辨識時） | 經過，不保存 | 應用程式功能 | 選用 |
| 應用程式活動 › 應用程式互動（內測期間的使用記錄） | 是 | 數據分析 | 必要（內測期間沒有開關，見下） |
| 應用程式資訊與效能 › 當機記錄、診斷 | 是 | 數據分析、修正錯誤 | 必要 |
| 裝置或其他 ID › 匿名安裝代號 | 是 | 應用程式功能（每天的免費積分）、數據分析 | 必要 |
| 手帳、日記、照片、筆記、功過格（開了同步） | 只存我們看不到的密文 | 應用程式功能（同步） | 選用；Google 的表單裡「端對端加密、開發者無法讀取」的資料可以不申報，仍建議在隱私權政策裡說 |

不收集：位置、聯絡人、行事曆（系統的）、健康、網頁瀏覽記錄、廣告 ID。

**待你決定**：內測期間使用記錄一律送出、沒有開關，是 11-21 定的。正式發布（內測結束）後，建議在 設定 加一個開關、預設開著，
資料安全性表單就能改填「選用」。

## App 裡改了什麼

- `app/build.gradle.kts`：`store` 維度兩個 flavor，`site` 和 `play`。`BuildConfig.STORE`。
  建置指令變成 `assembleSiteDebug`、`testSiteDebugUnitTest`、`lintSiteDebug`，Play 版是 `…PlayDebug`；CI 兩個都跑。
- `app/src/site/`：自動更新的安裝部分（`installApk`、`InstallReceiver`）、`REQUEST_INSTALL_PACKAGES`、付款頁回來的 `lotus://paid`。
- `app/src/play/`：`PlayBilling`（Billing Library 9）。
- `store/Payments`（main）：商店只認這一個介面；網站版是付款頁，Play 版是 Play 結算。
- 設定的版本那一行：自己不更新的版本（Play、除錯版）只顯示版本號，不再假裝「已是最新版本」。
- 答案的長按選單：「回報」。說明會送出什麼（這一則回答的字和你寫的一句），送到意見回饋，不公開；兩個版本都有。

## 服務裡改了什麼

- `server/src/play.ts`：服務帳號的存取權杖（RS256 JWT，WebCrypto）、`purchases.products.get`、`consume`、Voided Purchases，判斷一筆是否加積分（`playVerdict`）。
- `GET /v1/shop?store=play`、`POST /v1/play/purchase`；每天的排程多做一次退款核對（`Quota.voidedOnce`）。
- 測試：`server/test/play.test.ts`（各個部分），`server/test/play-flow.test.ts`（整個 Worker 照手機的問法跑一遍：加一次、重送不加、
  別人的不加、處理中不加、Google 連不上時不加也不丟、退款扣回一次；Google 是替身）。

## 網站改了什麼

- `site/delete.html`：刪除帳號的說明頁（Play Console 要的網址）。
- `site/privacy.html`：Google Play 付款、回報回答、加密同步、自己刪帳號。`site/terms.html`：Google Play 的付款和退款。
- `site/index.html`：「沒有追蹤」改成如實的「沒有廣告，也沒有第三方的追蹤或分析程式」，內測的使用記錄只送到我們自己的服務。

## 驗證到哪裡

- JVM 測試（兩個版本共用）、兩個版本的 lint、Play 版的 release AAB 和網站版的 release APK（R8 都過）：都在這台 Mac 上跑過。
- Play 版 AAB 裡：有 `com.android.vending.BILLING`，沒有 `REQUEST_INSTALL_PACKAGES`，也沒有我們的安裝程式；已簽名。
- 拋棄式模擬器（`claude-play-api35`，有 Play 商店）：Play 版能開、商店頁顯示 Google Play 的付款說明；回報的對話框跑過儀器測試。
- **還沒驗證**：真的經 Google Play 付一筆。這要等 App 上傳到 Play Console 的測試軌道、建好四個商品、設好服務帳號、部署服務之後，
  用授權測試人員的帳號在真手機上買一次，看積分到帳、`積分記錄` 有「購買」，再在 Console 退款，隔天看扣回。
