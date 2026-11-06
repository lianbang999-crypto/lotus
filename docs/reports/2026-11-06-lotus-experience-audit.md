# 蓮寶試用與體驗檢查

日期：2026-11-06。目的：發現體驗細節及應優先處理的問題；未修改應用程式碼。

## 環境與範圍

在全新隔離的 Android 35 模擬器上安裝工作區 debug APK，SHA-256：`163647d2ec13e552fc14a39b776d42be0d1b98785d7a185d5e50d0b342a660a0`。測試用的待辦、白豆、計數和附件均為隔離資料。原有模擬器和其中的資料未作還原或清除。測試期間工作區持續有其他未提交修改，因此以下是對該 APK 和檢查當時源碼的結果，不保證等同後續建置。

## 已重現的問題

### P1｜恢復快照後，對話附件可能無法恢復

在隔離模擬器選入文字檔並送出，斷網使回答失敗；確認訊息和附件檔已保存。匯出 ZIP，資料庫有該訊息 ID，但 ZIP 只有 `manifest.json`、`lotus.db` 和設定，沒有附件。接著恢復建立附件前的空快照，重新啟動後附件檔消失；再恢復程式自動建立的「恢復前」快照，對話與失敗提示回來，但附件檔及畫面上的檔名沒有回來。

這不會刪除使用者原來從檔案選擇器挑選的來源檔，但可能失去蓮寶保存在對話裡的附件副本；照片等來源若已不在裝置則影響更大。設定頁說恢復前快照可再恢復，未說明附件例外。換機還原雖未單獨實測，但匯出 ZIP 不含附件的事實已驗證。關聯：[Backups.kt](../../app/src/main/java/org/foyue/lotus/data/Backups.kt)、[Attachments.kt](../../app/src/main/java/org/foyue/lotus/assistant/Attachments.kt#L59)。

建議優先處理備份、快照及還原過程中的附件完整性，再驗證中斷、跨裝置與舊版備份相容；修復前應清楚說明現有限制，尤其避免對恢復前快照作超出實際範圍的承諾。

### P1｜長文字附件被截斷，但畫面未告知

離線選入 20,012 個 ASCII 字元的測試檔，畫面只顯示檔名，未提示截斷；送出後檢查 App 的附件副本為 20,000 bytes，檔尾測試標記不在副本中。因為網路關閉，沒有發送到模型。源碼限制文字為 20,000 個 UTF-16 單位；使用者可能以為整份文件已供蓮寶閱讀。[Attachments.kt](../../app/src/main/java/org/foyue/lotus/assistant/Attachments.kt#L149)

建議選入時明確顯示可處理範圍，讓使用者決定是否繼續，並避免超大檔先完整讀入記憶體。源碼亦顯示 PDF 最多處理前四頁，但未實際用五頁 PDF 測試，應另行驗證提示及實際送出內容。

### P2｜待辦完成勾選缺少可辨識的名稱

在今日抽屜建立 `UX_TEST_TASK` 並勾選；UI Automator 的無障礙樹中，勾選節點為 `checkable=true`、`checked=true`，卻標為 `NAF=true`，且文字與 content-description 均為空，標題是另一個節點。TalkBack 實際朗讀方式尚未測，不能斷言所有輔助技術都無法使用；但需要給勾選動作清楚對應事項的名稱並實測。[DayList.kt](../../app/src/main/java/org/foyue/lotus/feature/journal/DayList.kt#L320)

### 體驗細節｜功過格與空狀態並列

啟用功過格、沒有其他定課時，功課頁的定課區同時顯示「還沒有定課」和「功過格」一列。這不影響放豆，但可能讓人以為功過格尚未啟用。建議依實際分組調整空狀態或措辭。[PracticeScreen.kt](../../app/src/main/java/org/foyue/lotus/feature/nianfo/PracticeScreen.kt#L233)

## 其他需進一步驗證的程式風險

- 模型設定修改後未儲存就按「測試連線」，源碼顯示測試讀取已儲存設定；舊測試結果也可能留在畫面。尚未用可控服務重現。[SettingsScreen.kt](../../app/src/main/java/org/foyue/lotus/feature/settings/SettingsScreen.kt#L208)
- 念佛改舊日數目時，畫面可能在資料庫寫入完成前顯示修改成功；跨午夜打開的日期選單與寫入失敗情況也需隔離故障注入。尚未重現。[NianfoScreen.kt](../../app/src/main/java/org/foyue/lotus/feature/nianfo/NianfoScreen.kt)
- 跨訊息選圖時，手機端可能把超過六張圖片送到服務；本地服務端程式碼會在送上游前裁到六張，但個人 API key 直連路徑不同。尚未攔截網路或驗證線上部署版本。[AssistantEngine.kt](../../app/src/main/java/org/foyue/lotus/assistant/AssistantEngine.kt)

## 已試通的流程與限制

- 手帳：新增測試待辦、勾選，強制停止並重開後首頁仍顯示今日待辦完成。
- 念佛：進入計數器，普通頁與靜默頁各點一次，返回顯示 2 聲；未驗證實機按鍵、震動與長時間計數。
- 功過格：啟用、放下白豆，當日頁可見該筆；未測寫入失敗或整日刪除。
- 閱讀：書架、嘉言錄目錄及文章可打開，長按正文出現劃線等選單，點劃線後選單收起；未核對劃線重啟後的定位。
- 聊天：只驗證斷網附件送出後的錯誤顯示及備份；本輪沒有實測線上回答、真實圖片辨識、語音、通知送達、真機、跨裝置還原或完整無障礙操作。
