# 蓮寶功能使用與錯誤檢查補充報告

日期：2026-11-03  
範圍：目前 Android 工作樹的功能程式碼、JVM 單元測試與隔離模擬器；只提出報告。前一份 [UI／UX 與 Lifebear 對照報告](2026-11-03-uiux-lifebear-audit.md) 使用舊 APK，本報告另行標記版本及證據。

## 優先處理

1. **自有書的備份缺口**：目前匯出備份不含使用者匯入的書，換手機只還原蓮寶備份時無法還原書的文字。程式碼可直接確認備份範圍；尚未在新手機實測還原。
2. **念佛撤銷的對象與失敗處理**：隔離模擬器已重現切回甲功課後按撤銷，乙功課的數目減少，畫面未指明對象；儲存失敗時提示及撤銷歷史的風險仍需故障注入。
3. **手帳快速新增**：依程式碼，明寫「提醒我」不會自動設提醒；日記內容中的「今天」可能改變原本從日曆選定的日期；超過 2,000 字會被截斷。需在 UI 重現並確認設計意圖。
4. **達標後繼續計數，隨喜畫面不收起**：已在隔離模擬器重現；數字顯示 2，未證實計數錯誤。
5. **重複事件編輯及失敗後重試**：修改單次出現時會直接改系列；另外保存記錄及安排提醒不是同一個原子操作。應明示影響範圍並測試部分成功後的結果。

## 版本與測試界線

- 從目前工作樹離線建置 debug APK，包名 `org.foyue.lotus.dev`，版本 `0.1.0`、versionCode 1。建置前 APK SHA-256 為 `26ce861e1091e49e76b91b1a70bb635c128e11b28dc57a936d1377dd06627680`；建置後為 `8c49459a9ead52dc2934c6493794648a1a9aba1e9058983e1c18f0974d37dece`，檔案於本次更新。這證明產物已變動，不能單靠雜湊證明每個功能都正確。
- 執行 `:app:testDebugUnitTest --rerun --offline`：JVM 55 個測試組、288 項、0 失敗、0 跳過。測試包含 fake DAO 等替身；不等同真實 Room、裝置、提醒或網路服務全流程測試。
- 測試模擬器為 Android API 35，`lotus-api35` 以 read-only 啟動，安裝本次 APK。測試僅使用隔離資料；未動真實使用者資料。
- Android 裝置測試共 18 項通過：`BackupTest` 3 項（以獨立測試資料庫和測試設定檔檢查匯出、還原與拒絕損壞檔）；`RecitationCorrectionDbTest` 2 項及 `AgendaTest` 13 項（使用真實 Room 的記憶體資料庫，時間來源固定為測試時間）。先前 Gradle 多類別過濾實際只執行了 `BackupTest`，另外兩類透過 AndroidJUnitRunner 補跑；紀錄在 `evidence/function-audit-20261103/tests/instrumentation-result.txt`。這些測試沒有驗證自有書跨裝置備份、真正的通知送達或網路服務。
- 下列項目分別標註「程式碼確認的行為」、「程式碼推演」或「實測」。程式碼推演的結果不是已在手機重現的事實；出錯或故障路徑需要注入對應條件才可驗證。
- 隔離模擬器上，手帳「＋」輸入測試事項 `QA-journal-remember` 並保存後，該事項出現在日期格和當日抽屜；點開後編輯頁保留標題和日期（截圖 `evidence/function-audit-20261103/journal/reopened.png`）。這只驗證同一次 app 執行中的保存和重新開啟，未測 app 重啟後持久性或通知。
- 中文輸入輔助工具在該模擬器因缺少舊測試運行器的系統類而中止；中文日記日期及「提醒我」例句未能做有效 UI 重現，以下只列為程式碼推演。
- 尚未驗證真機、TalkBack、系統通知送達、外部 AI 網路服務、實際備份跨裝置還原，以及全部功能和異常狀態。

## 發現

### P1｜自有書不在備份內，換裝置還原後不會帶回

**證據：程式碼確認備份內容；未實測跨裝置還原。** 自己匯入的書以 `mine-*.db` 保存在 `noBackupFilesDir/corpus/books`（[CorpusStore.kt](../../app/src/main/java/org/foyue/lotus/corpus/CorpusStore.kt#L43)）；匯出 zip 只收清單、Room 資料庫、可選 WAL 和設定（[Backups.kt](../../app/src/main/java/org/foyue/lotus/data/Backups.kt#L161)）。因此僅憑這份備份換手機，無法帶回自有書的文字；原手機或使用者原始檔若仍在，不代表已經遺失。

**建議：**把自有書納入備份與還原，並保留舊版備份相容；在隔離模擬器匯入測試 TXT，匯出檢查內容，再在第二份隔離資料還原後逐字核對。也應在移除自有書時清楚說明其不能像下載書一樣重新下載。不要在正式使用者資料上進行刪書測試。

### P1｜切換功課後的撤銷會影響另一功課

**證據：新版 APK、Android 35 隔離模擬器實測兩次，加上程式碼檢查。** 在「南無阿彌陀佛」計 1、切到「阿彌陀佛」計 1，切回前者後按撤銷：目前數字仍是 1，切回後者後由 1 變為 0，未見指明受影響功課的提示。畫面顯示 A，但 [NianfoViewModel](../../app/src/main/java/org/foyue/lotus/feature/nianfo/NianfoScreen.kt#L123) 的撤銷沒有傳目前功課，[RecitationCounter](../../app/src/main/java/org/foyue/lotus/feature/nianfo/RecitationCounter.kt#L177) 按全域最近操作選擇要回退的記錄，因此回退了 B 而 A 不變。截圖在 `evidence/function-audit-20261103/counter/`。按鈕名稱「撤銷上一次」可被解讀為全域；但若介面沒有指明對象，用戶在 A 畫面容易誤以為撤銷 A。

**建議：**明確決定撤銷是目前功課還是全域；若保留全域，執行前或結果中明示功課、日期和數量。用隔離資料測 A、B 交替計數及撤銷，並查看兩者數字和重新開啟後結果；不要改變計數的精確性。

### P2｜達標後繼續計數，隨喜畫面停留

**證據：新版 APK、Android 35 隔離模擬器實測一次。** 把「阿彌陀佛」目標設為 1，當日從 0 開始；兩次輕點相隔約 700 ms，計數顯示 2。等待至少 4 秒後，隨喜蓮寶及「今日目標圓滿・隨喜」仍然顯示，沒有回到「今日」。正常的程式設定為 2,400 ms（[NianfoScreen.kt](../../app/src/main/java/org/foyue/lotus/feature/nianfo/NianfoScreen.kt#L195)）。重現畫面：`evidence/function-audit-20261103/counter/goal-stuck.png`、`goal-after-wait.png`。這是畫面狀態問題，本次顯示的數字 2 不表明計數有誤。

**建議：**達標後繼續計數不應取消隨喜畫面的復原；回歸單次達標、達標後多次輕點、切換功課與離開頁面等情況，同時檢查計數持久化。

### P1｜快速新增可丟失超長日記尾文

**證據：程式碼確認輸入限制；尚未實測貼上。** 快速新增輸入以 `take(2_000)` 截斷（[QuickAddSheet.kt](../../app/src/main/java/org/foyue/lotus/feature/journal/QuickAddSheet.kt#L188)）；日記編輯器允許更長內容。當輸入被識別為日記時，快速新增不提供非日記用的「更多」入口（同檔第 260–292 行）。上限本身可以是產品選擇，但目前程式中看不到超限提示。

**建議：**在隔離測試中貼入超過 2,000 字、末尾帶辨識標記的日記，檢查貼上後及保存後尾文。允許足夠長的日記，或在截斷前明確告知並提供完整編輯入口，避免用戶誤以為全文保存。

### P1｜快速新增「提醒我」未設提醒

**證據：程式碼推演；未檢查實際通知。** 在手帳快速新增輸入「明天早上六點提醒我做早課」，時間與日期可由 [QuickParse](../../app/src/main/java/org/foyue/lotus/core/QuickParse.kt#L26) 推測，但 [QuickAddSheet](../../app/src/main/java/org/foyue/lotus/feature/journal/QuickAddSheet.kt#L140) 儲存時只帶標題、時間和分類；[Record](../../app/src/main/java/org/foyue/lotus/data/Records.kt#L74) 的提醒預設是 `null`，代表沒有提醒。直接儲存可能留下有時間、但沒有提醒的事項。

**建議：**在隔離資料保存該例句，重新打開詳情核對提醒欄位，再測通知權限、精確鬧鐘及實際送達。對明確提醒需求要設置可見的提醒或要求用戶確認，不能只保存時間而讓人以為會通知。

### P2｜日曆選定日期可能被日記正文改寫

**證據：程式碼推演；未實測。** 從非今日的日期開啟快速新增，輸入超過 40 字、以「今天……」開頭且沒有時間的日記；解析器仍以系統今天計算日期（[QuickParse.kt](../../app/src/main/java/org/foyue/lotus/core/QuickParse.kt#L37)），而快速新增的日期優先序是手動修改、文字猜測、入口日期（[QuickAddSheet.kt](../../app/src/main/java/org/foyue/lotus/feature/journal/QuickAddSheet.kt#L112)）。日期 chip 會顯示結果，所以不是完全沒有提示，但可能違背使用者選定的日曆上下文。

**建議：**實測在昨天寫「今天……」的長日記，檢查日期 chip 和保存位置；考慮對日記優先採用日曆入口日期，並保持用戶手動更改日期的能力。

### P2｜編輯重複事項時可能改動整個系列

**證據：程式碼推演；尚未在 UI 實測。** 從某次重複日程打開編輯器時，編輯器載入系列原始日期（[ItemEditorScreen.kt](../../app/src/main/java/org/foyue/lotus/feature/journal/ItemEditorScreen.kt#L130)），保存會直接更新原始記錄（同檔第 182–205 行），沒有在保存時選「這一次／之後／全部」的明示步驟。這可能使使用者從未來某一次修改時，也改變過往日期上所顯示的標題或時間。是否需要單次修改應先釐清產品設計。

**建議：**隔離資料建每日事件，從未來某一天修改標題，核對過去、當天、未來及既有完成狀態；顯示實際作用範圍，必要時提供單次／之後／整個系列的選擇。

### P2｜儲存與提醒安排部分成功時可能誤導重試

**證據：程式碼推演；尚未故障注入。** [Agenda.save](../../app/src/main/java/org/foyue/lotus/feature/journal/Agenda.kt#L180) 先提交資料庫，再安排提醒。如果後者拋錯，快速新增將整個操作當成失敗並保留內容（[QuickAddSheet.kt](../../app/src/main/java/org/foyue/lotus/feature/journal/QuickAddSheet.kt#L151)），但資料可能已存在；直接重試可能再建一筆。完整編輯器的保存協程只有 `try/finally`、沒有此處的失敗提示（[ItemEditorScreen.kt](../../app/src/main/java/org/foyue/lotus/feature/journal/ItemEditorScreen.kt#L201)）。

**建議：**分別注入資料庫失敗與提醒設定失敗，檢查保存結果、使用者提示、輸入保留和重試後資料筆數。應明確區分「記錄已保存、提醒未安排」與「記錄未保存」，重試需具冪等性。

### P2｜計數寫入及撤銷失敗可能被後續成功掩蓋

**證據：程式碼推演和既有 fake DAO 測試；未實測 Room 故障。** [RecitationCounter.kt](../../app/src/main/java/org/foyue/lotus/feature/nianfo/RecitationCounter.kt#L72) 在操作失敗時將 `failed` 設為真，下一個成功操作又設回假；快速連按時失敗提示可能很短。撤銷則先把最近 entry 從記憶體移除，之後才寫資料庫（同檔第 177–190 行）；若寫入拋錯，該 entry 未見恢復。既有 fake DAO 測試不能證明真實資料庫與 UI 的失敗回饋。

**建議：**注入一次寫入失敗，隨後成功；再注入一次撤銷失敗並再次撤銷，核對 UI 提示、資料庫值和可撤銷項目。以用戶能察覺的方式呈現失敗並保留可安全重試的狀態。

### P2｜相同文字重複時，改版後劃線可能回到錯處

**證據：程式碼推演；未以改版經書實測。** [Passage.kt](../../app/src/main/java/org/foyue/lotus/feature/reader/Passage.kt#L125) 在舊位置文字不符後，使用同段中 `indexOf(quote)` 的第一個匹配。若原段同一句出現兩次，使用者畫在第二處，而文章前面新增文字使舊 offset 失效，可能回落到第一處。筆記本身仍保留，但畫線位置可能誤導。

**建議：**以含兩處相同詞句的測試經文標註第二處，插入前文後核對位置；重複匹配有歧義時應保留筆記並避免肯定地畫在錯處，或使用可驗證的上下文重定位。

### P3｜下載經書的離線頁缺少頁內重試

**證據：程式碼確認載入流程；未做網路切換實測。** 下載索引只在 [LibraryViewModel](../../app/src/main/java/org/foyue/lotus/feature/reader/LibraryScreen.kt#L66) 初始化時請求；失敗畫面僅顯示說明（同檔第 121、156 行），未見頁內重試或網路恢復時重抓。網路恢復後留在此頁，可能仍停在離線畫面。

**建議：**在沒有索引快取的隔離資料上先關網打開頁面，再恢復網路；提供明確重試，避免依賴返回後重新進入。

### P3｜朗讀引擎初始化失敗後的重試可能卡住

**證據：程式碼推演；未禁用系統 TTS 驗證。** [Speaker.kt](../../app/src/main/java/org/foyue/lotus/core/Speaker.kt#L48) 首次初始化失敗時清除 pending，但保留 engine；下次朗讀遇到 engine 存在而 `ready=false`，只放入 pending，沒有再次初始化。可能顯示正在朗讀但沒有聲音，直到進程重新啟動。

**建議：**在隔離環境禁用 TTS 或移除中文語音，先觸發失敗、再恢復語音並重試；提供清楚錯誤及可用的重試路徑。

## 建議後續測試

按資料安全優先：自有書備份與還原 → 功課 A/B 撤銷及計數持久化 → 長日記／手帳日期／提醒 → 重複事項修改範圍 → 寫入與網路故障注入 → 閱讀器標註及 TTS。每項均在隔離測試資料上執行，記錄操作前後的可見狀態與資料庫結果；完成後再於實機檢查通知及輔助功能。
