# 蓮寶 Lotus V2 Android 模擬器體驗測試

測試於 2026-11-23 晚間至 11-24 凌晨進行（紐約時間）。使用既有的 `lotus-qa-20261121`（`emulator-5570`），Pixel 6 規格、Android 15（API 35）Google APIs 系統映像、1080 × 2400、字體縮放 1.0。透過實際畫面操作，搭配 Android 權限、媒體工作階段及裝置內 APK 的核對。流程使用訪客與既有開發測試資料，網路流程使用實際服務。

## 安裝結果

| 版本 | 模擬器結果 |
| --- | --- |
| 官網正式包 `org.foyue.lotus` | 已安裝並啟動 **0.3.3（版本碼 15）**。裝置內 APK 的 SHA-256 與官網發行資訊一致。 |
| 專案開發包 `org.foyue.lotus.dev` | 原先已安裝 **0.3.3（版本碼 15）**，其裝置內 APK 與目前工作區的 Gradle 建置逐位元一致。兩包並存，可以在同一臺模擬器試用新版放生池。 |

目前工作區 HEAD 為 `f81544a`，最後一筆 Android 變更是 `c71f3a3`（放生池養成與按天開放水域）。這筆變更在官網 0.3.3 標版之後，以下水路測試以開發包為準。[官網發行資訊](https://lotus-api.foyue.org/v1/app/release.json) · [安裝與雜湊紀錄](../../output/lotus-v2-ux-2026-11-23/installed-after.txt)

## 實測結果

| 路徑 | 看到的結果 |
| --- | --- |
| 蓮寶首頁 → 新增提醒 → 手帳 | 首次開啟可直接閱讀和操作。點「明天早上六點提醒我做早課」先填入輸入框，送出後顯示「11月24日 週二 06:00 · 提前 30 分鐘提醒」。當天抽屜在確認前是空的。確認後顯示「已記下」，從卡片跳到手帳可看見 06:00 的「做早課」。通知授權問題見下方。[確認卡](../../output/lotus-v2-ux-2026-11-23/screenshots/04-release-assistant-proposal.png) · [確認前](../../output/lotus-v2-ux-2026-11-23/screenshots/06-release-day-before-confirm.png) · [寫入後](../../output/lotus-v2-ux-2026-11-23/screenshots/08-release-assistant-journal-link.png) |
| 手帳 → 快速新增 | 點月曆右上「＋」，輸入測試文字，預覽為「待辦 · 今天」。按箭頭後，待辦出現在當天月曆，也出現撤銷入口。[新增後](../../output/lotus-v2-ux-2026-11-23/screenshots/45-release-quick-added.png) |
| 功課 → 念珠 | 從 0 聲點三次到 3 聲，上拉設定面板後撤銷為 2 聲。進入燈熄的靜默模式再點一次，返回後顯示 3 聲。結束本座顯示「這一座 3 聲」和回向偈，重開 App 後仍為 3 聲。最後用「改數目」恢復到 0 聲。[結束本座](../../output/lotus-v2-ux-2026-11-23/screenshots/20-release-dedication.png) · [重開後](../../output/lotus-v2-ux-2026-11-23/screenshots/21-release-counter-after-reopen.png) |
| 閱讀 → 嘉言錄 | 書架首三本為白話精選讀本、念佛 600 問、嘉言錄。從〈八、釋普通疑惑〉的小題「論預防災禍」直達正文，標題與原文、白話都可讀。新增書籤後可移除，回書架點「繼續閱讀」回到同一小題。[小題清單](../../output/lotus-v2-ux-2026-11-23/screenshots/23-release-reader-subhead-list.png) · [續讀定位](../../output/lotus-v2-ux-2026-11-23/screenshots/26-release-reader-resumed.png) |
| 聽 → 《佛說阿彌陀經》第 1 講 | Android 媒體工作階段顯示串流進入播放狀態。按暫停後為 `PAUSED`，位置約 12.6 秒。關閉小播放器後，列表顯示「接著聽 · 第1講 · 聽到 0:12」。[接著聽](../../output/lotus-v2-ux-2026-11-23/screenshots/32-release-listen-resume.png) · [媒體狀態](../../output/lotus-v2-ux-2026-11-23/media-state-paused.txt) |
| 開發包 → 放生池 | 池面有魚群與水波，點木桶可見魚從桶口入水。從岸邊路牌打開水路地圖，點未開放的「河」仍留在地圖。放完一桶後再開地圖，「河」由還差 2 天變為 1 天，水路上的珠點跟著更新。[池面](../../output/lotus-v2-ux-2026-11-23/screenshots/34-dev-pond-settled.png) · [放生前地圖](../../output/lotus-v2-ux-2026-11-23/screenshots/35-dev-pond-map.png) · [放完一桶後](../../output/lotus-v2-ux-2026-11-23/screenshots/41-dev-pond-map-after-bucket.png) |

值得保留的體驗是提醒先給日期和時間供核對，再由使用者確認，並能直接回到那天的手帳。念珠可在大面積畫面上點按，靜默後仍能沿用相同的動作。長篇經文的小題與續讀落點也確實減少來回翻找。

## 改進建議

### P1　助理新增的提醒缺少通知授權提示

**重現。** 全新安裝、通知權限未授予時，從首頁範例建立早課提醒，點卡片「確認」。卡片顯示「已記下」，手帳已有時間和鈴鐺，但系統 `POST_NOTIFICATIONS` 仍為 `granted=false`，確認時沒有系統授權或後續提示。打開同一筆行程，從手動編輯器按「保存」，當即出現 Android 通知授權。這次核對的是通知權限與 UI，已在提醒時間前清除測試行程。[已記下](../../output/lotus-v2-ux-2026-11-23/screenshots/07-release-assistant-confirmed.png) · [權限結果](../../output/lotus-v2-ux-2026-11-23/assistant-notification-permission.txt) · [手動保存的授權視窗](../../output/lotus-v2-ux-2026-11-23/screenshots/10-release-manual-save-permission.png)

**建議。** 助理確認含提醒的行程時沿用手動編輯器的通知授權流程。拒絕或略過授權時照常保留行程，在結果卡明示「日程已記下。開啟通知後才會收到提醒」，旁邊提供「開啟通知」。通知可用後，再根據系統狀態提示是否能準時送達。驗收時以全新安裝和已拒絕通知兩種狀態，各測一次助理和手動保存。

### P2　把「撤銷上一次」放進計數設定的首屏

**重現。** 念珠點三次後，點上方佛號打開設定。預設半開時「改數目」完整顯示，下一列「撤銷上一次」落在導覽列下方，畫面只剩一小段。抓著把手上拉後，可以按到撤銷，數字從 3 聲回到 2 聲。[半開](../../output/lotus-v2-ux-2026-11-23/screenshots/15-release-counter-controls.png) · [展開](../../output/lotus-v2-ux-2026-11-23/screenshots/16-release-counter-controls-expanded.png)

**建議。** 把兩個更正動作移到設定紙的首屏，讓使用者按佛號後就能讀到、點到完整一行。用本次尺寸及較大的系統字體驗收，並核對沒有可撤銷的計數時的畫面。

### P2　在放生池地圖的下一站旁說清楚剩餘天數

**重現。** 地圖首屏的「河」下只見小桶與數字 2，未標單位。點河沒有看到可見的文字回饋。無障礙名稱已寫「河，再走 2 天就到」，而「放完一桶的那天，算作走一天的路」要滑到地圖底才看見。實際放完一桶後數字變為 1。[首屏](../../output/lotus-v2-ux-2026-11-23/screenshots/35-dev-pond-map.png) · [地圖底部](../../output/lotus-v2-ux-2026-11-23/screenshots/37-dev-pond-map-rule.png)

**建議。** 只在下一片水域旁寫「還差 2 天」，點該水域時顯示一次現有規則「放完一桶的那天，算作走一天的路」。同一位置放完一桶後應更新為「還差 1 天」。現有水路畫面和霧層就足以表達其他水域的狀態。

## 測試範圍

本輪是單臺 Android 15 模擬器的操作抽測。此段操作期間，Android 事件記錄沒有兩個蓮寶套件的當機或無回應事件。真機的聲音、震動、通知到時送達、舊版原地升級、付費、跨裝置同步和跨日養成留待另測。Gradle 判定 Debug 建置和 JVM 測試輸出為最新，這次 lint 重跑得到 0 errors、88 warnings、7 hints。[Gradle 輸出](../../output/lotus-v2-ux-2026-11-23/gradle.log)

測後已刪除測試日程與待辦，計數恢復為 0 聲。正式版保留本輪的測試對話、閱讀進度和播放位置，開發包保留放完一桶後的地圖進度。模擬器停在正式版。[待辦刪除結果](../../output/lotus-v2-ux-2026-11-23/screenshots/47-release-test-todo-removed.png)
