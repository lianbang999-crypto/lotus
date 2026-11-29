# 蓮寶 Lotus V2 0.3.6 體驗複測

2026-11-28，紐約時間。沿用上輪的 `lotus-qa-20261121`，本輪序號為 `emulator-5574`。Android 15（API 35）Google APIs 映像，Pixel 6 規格，1080 × 2400，系統字體縮放 1.0。App 介面使用英文，以下同時標明主要操作的中文名稱。網路對話、播放與本機排程皆使用實際功能。[上輪報告](2026-11-24-lotus-v2-android-ux.md)

## 更新與資料保留

在原本的官網版 **0.3.3（版本碼 15）** 開啟 App，看到「新版本 0.3.6 已經下載好了」。從 App 點安裝，依 Android 的提示暫時允許蓮寶安裝來源，再確認系統更新。完成後原地升為 **0.3.6（版本碼 19）**，首次安裝時間仍是 11 月 23 日，裝置內 APK 的 SHA-256 與官網發行資訊一致。重新打開 App，《嘉言錄》的〈八、釋普通疑惑〉續讀項目及《佛說阿彌陀經》第 1 講的 0:12 播放位置都保留。測後已還原安裝來源權限。[官網發行資訊](https://lotus-api.foyue.org/v1/app/release.json) · [安裝前](../../output/lotus-v2-ux-2026-11-28/avd-before.txt) · [App 更新提示](../../output/lotus-v2-ux-2026-11-28/screenshots/01-update-ready.png) · [升級後](../../output/lotus-v2-ux-2026-11-28/avd-after-update.txt) · [續讀](../../output/lotus-v2-ux-2026-11-28/screenshots/07-release-library-migrated.png) · [續聽](../../output/lotus-v2-ux-2026-11-28/screenshots/08-release-listen-migrated.png)

## 官網正式版的實測

| 路徑 | 實測結果 |
| --- | --- |
| 正式版的英文介面 | 升級後書架、聽、手帳、功課及主要控制項顯示英文。經文、佛號與書名保留中文。用英文請蓮寶明早 06:00 提醒澆水，收到了英文待辦確認卡，按確認後能從卡片到手帳。授權問題見下方。[英文首頁](../../output/lotus-v2-ux-2026-11-28/screenshots/06-release-home-en.png) · [英文確認卡](../../output/lotus-v2-ux-2026-11-28/screenshots/10-release-assistant-proposal.png) |
| 通知送達及按鈕 | 授予通知和準時鬧鐘權限後，兩筆 22:47 的待辦在 App 退到背景時送達。「完成」關掉 `QA-Finish` 通知並實際勾選待辦。對 `QA-Defer` 按「10 分鐘後」，通知收起，約十分鐘後的 22:57:51 再次送達；點通知會打開同一天的手帳並顯示該筆待辦。另驗到 11 月 29 日 20:00 已排齋日前晚提醒。[兩筆通知](../../output/lotus-v2-ux-2026-11-28/screenshots/34-notifications-delivered.png) · [再次排程](../../output/lotus-v2-ux-2026-11-28/snooze-alarm.txt) · [再次送達](../../output/lotus-v2-ux-2026-11-28/screenshots/55-snoozed-notification-delivered.png) · [送達時間](../../output/lotus-v2-ux-2026-11-28/snoozed-delivery-event.txt) · [齋日前晚排程](../../output/lotus-v2-ux-2026-11-28/fast-eve-scheduled.txt) |
| 桌面「今天」小工具 | 從 Pixel Launcher 加入正式包的小工具，能顯示當天安排，點日期會開啟同一天的抽屜。在桌面切換 `QA-Finish` 的勾選，從已完成變成未完成，再變回已完成，操作全程留在桌面。[未完成](../../output/lotus-v2-ux-2026-11-28/screenshots/38-widget-reopened-task.png) · [已完成](../../output/lotus-v2-ux-2026-11-28/screenshots/39-widget-checked-task.png) |
| 計數與打卡 | 念珠三次點按到 3 聲，展開設定面板後撤銷到 2 聲。功課頁的打卡由 1 天變成 2 天，打卡月曆也顯示本月 2 天。測完把計數更正回 0。[撤銷結果](../../output/lotus-v2-ux-2026-11-28/screenshots/24-release-counter-undo.png) · [打卡月曆](../../output/lotus-v2-ux-2026-11-28/screenshots/26-release-check-in.png) |
| 《嘉言錄》海報 | 在書頁點分享，預覽後存圖，Android 寫出 1080 × 1610 PNG。對原圖解碼成功，QR 內容為 `https://lotus.foyue.org/s?b=jy`。將該網址指定交給正式版開啟，畫面跳到《嘉言錄》書頁。[成品 PNG](../../output/lotus-v2-ux-2026-11-28/jia-yan-lu-book-poster.png) · [解碼結果](../../output/lotus-v2-ux-2026-11-28/poster-qr.txt) · [App 書頁](../../output/lotus-v2-ux-2026-11-28/screenshots/54-release-poster-link-book.png) |
| 聽過的音訊離線續播 | 先連網播放《佛說阿彌陀經》第 1 講，再關閉播放器並切斷 Wi-Fi 和流動數據。確認 Android 沒有預設網路後，從「接著聽」重新播放同一集，媒體工作階段進入 `PLAYING`，位置約 38.8 秒；再次暫停時在 44.1 秒。這段已暫存的音訊能離線續播。[斷網狀態](../../output/lotus-v2-ux-2026-11-28/offline-network.txt) · [播放狀態](../../output/lotus-v2-ux-2026-11-28/offline-media-playing.txt) · [暫停位置](../../output/lotus-v2-ux-2026-11-28/offline-media-paused.txt) |
| 放生池 | 池岸的路牌與攤子現在分開。路牌可開水路圖，點攤子可開市場，兩個入口都可直接返回池面。[池岸](../../output/lotus-v2-ux-2026-11-28/screenshots/30-release-pond.png) · [水路圖](../../output/lotus-v2-ux-2026-11-28/screenshots/31-release-pond-map.png) · [市場](../../output/lotus-v2-ux-2026-11-28/screenshots/32-release-pond-market.png) |

## 建議優先處理

1. **P1　助理確認提醒後，補上通知授權狀態。** 0.3.6 在升級後開啟時會彈出 Android 通知授權。選擇拒絕後，從蓮寶確認含時間的待辦，卡片仍顯示「已記下」（`Kept`），Android 權限也仍是 `granted=false`。手動快速新增新的有提醒項目時會再出現授權視窗。建議在助理的結果卡保留成功寫入的資訊，並在權限未開時加上「開啟通知後才會收到提醒」和一個開啟通知的入口。驗收需覆蓋首次尚未詢問和曾拒絕通知的情況。[啟動授權](../../output/lotus-v2-ux-2026-11-28/screenshots/05-release-first-open.png) · [拒絕後的卡片](../../output/lotus-v2-ux-2026-11-28/screenshots/11-release-assistant-confirmed-denied.png) · [權限證據](../../output/lotus-v2-ux-2026-11-28/assistant-notification-permission.txt) · [手動新增對照](../../output/lotus-v2-ux-2026-11-28/screenshots/13-release-manual-notification-request.png)
2. **P2　提醒時間已過時，在快速新增說明。** 測試時在 22:39 輸入 22:43 的新行程，預覽仍顯示預設的「提前 30 分鐘」。該提醒時間已過，存好後 Android 沒有這筆即將送出的鬧鐘。建議提示「提前提醒的時間已過」，並提供「改為準時提醒」。驗收時分別建立四分鐘後及一小時後的行程，核對預覽和實際排程。[測試輸入與預覽](../../output/lotus-v2-ux-2026-11-28/screenshots/12-release-quick-task-preview.png)
3. **P2　計數更正與撤銷在首屏完整顯示。** 計數後點上方佛號，半開設定仍只露出「撤銷上一次」（`Undo the last one`）一小截，上拉後才可正常操作。把「改數目」和「撤銷上一次」移到首屏，驗收預設及較大系統字體。[半開](../../output/lotus-v2-ux-2026-11-28/screenshots/22-release-counter-half.png) · [展開](../../output/lotus-v2-ux-2026-11-28/screenshots/23-release-counter-expanded.png)
4. **P2　在水路圖直接標明剩餘天數。** 入口分開後容易找到地圖，但地圖下一站 `Stream` 下仍只有小桶與 3。無障礙名稱已說「還差 3 天」。建議在同一位置顯示單位，觸碰時補一句「放完一桶的那天，算作走一天的路」。[地圖首屏](../../output/lotus-v2-ux-2026-11-28/screenshots/31-release-pond-map.png)

## 11 月 28 日工作區的開發包

同一臺模擬器另將 `org.foyue.lotus.dev` 原地更新為工作區的 `siteDebug`。版本欄同樣是 0.3.6（19）。這一包採用 `7d34133` 加上 11 月 28 日未提交的改動，APK 雜湊與官網包不同。[開發包安裝紀錄](../../output/lotus-v2-ux-2026-11-28/avd-worktree-installed.txt)

- 功課首屏直接到練習圖塊，符合工作區暫停打卡的規格。切到靜默計數可見「輕點計數，長按開燈」的英文指引，長按返回後仍為 0 聲。[功課首屏](../../output/lotus-v2-ux-2026-11-28/screenshots/45-worktree-practice.png) · [靜默指引](../../output/lotus-v2-ux-2026-11-28/screenshots/46-worktree-quiet-guide.png)
- 手帳右上的顯示選單從底部展開，首屏同時可找到搜尋、月、週、日、待辦和選月份。點「週」後切到週間時間軸，測完切回月檢視。[選單](../../output/lotus-v2-ux-2026-11-28/screenshots/48-worktree-journal-view-sheet.png) · [週檢視](../../output/lotus-v2-ux-2026-11-28/screenshots/49-worktree-journal-week.png)
- 一次請蓮寶加兩筆待辦，兩列合用一張確認卡。按第一列的 ✕ 後只剩另一列等待確認，再點「不要」，兩列都顯示已取消。回手帳查看指定日期，當天仍是空的。[合併卡](../../output/lotus-v2-ux-2026-11-28/screenshots/50-worktree-assistant-group.png) · [取消單筆](../../output/lotus-v2-ux-2026-11-28/screenshots/51-worktree-assistant-one-left.png) · [手帳結果](../../output/lotus-v2-ux-2026-11-28/screenshots/53-worktree-journal-after-decline.png)
- Gradle 驗證通過。Debug 打包和網站版 JVM 測試為最新輸出，後者的既有結果為 958 項、0 失敗。網站版與 Play 版的 Debug lint 這輪實際重跑，各為 0 errors、143 warnings、9 hints。[Gradle 紀錄](../../output/lotus-v2-ux-2026-11-28/worktree-gradle.log)

測試後段的工作區版本號升為 **0.3.7（20）**。再次核對官網仍是 0.3.6，另將開發包原地更新到 0.3.7，核對裝置內 APK 與本機建置的雜湊，實測啟動、功課頁與手帳檢視選單。[0.3.7 安裝紀錄](../../output/lotus-v2-ux-2026-11-28/avd-worktree-0.3.7-installed.txt) · [功課頁](../../output/lotus-v2-ux-2026-11-28/screenshots/58-worktree-0.3.7-practice.png) · [手帳選單](../../output/lotus-v2-ux-2026-11-28/screenshots/59-worktree-0.3.7-journal-sheet.png)

## 範圍

本輪在單臺 Android 15 模擬器執行。Android 事件記錄在抽測期間未出現兩包的當機或無回應事件。Google Play 商店更新與付款、真機音訊和震動、齋日前一晚提醒的內容、跨裝置同步、掌心餵魚及放生池跨日養成、音檔全程離線留待另測。

測後刪除測試行程與待辦，計數恢復為 0。安裝來源、通知、準時鬧鐘及網路設定回到測前狀態。桌面小工具、海報、測試對話及續聽位置保留供查看。模擬器停在 0.3.7 開發包的功課頁。[待辦清理](../../output/lotus-v2-ux-2026-11-28/screenshots/57-release-final-reminder-removed.png) · [權限與網路](../../output/lotus-v2-ux-2026-11-28/permissions-and-network-restored.txt)
