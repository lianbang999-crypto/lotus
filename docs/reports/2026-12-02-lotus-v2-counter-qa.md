# 蓮寶 0.3.7 念佛計數器實測與改進建議

2026 年 12 月 2 日（美東），在全新 Android 15（API 35）模擬器實測官網 **0.3.7（版本碼 20）**。模擬器內 APK 的 SHA-256 與官網一致。操作經由 App 畫面與 Android 觸控事件完成，所有聲數均為隔離測試資料。[官網發行資訊](https://lotus-api.foyue.org/v1/app/release.json) · [安裝核對](../../output/lotus-counter-qa-0.3.7-2026-12-02/install.txt)

## 優先改善

1. **讓「撤銷上一次」按原本的加數扣回。** 用「阿彌陀佛」從 0 聲起，設為一下 10 聲、點兩次得到 20 聲。改回一下 1 聲，再強制停止並重開 App，畫面仍是 20 聲。按「撤銷上一次」後顯示 **19 聲，預期 10 聲**。同一次開啟期間，另一組 ×10 對照測試能從 131 聲正確撤回到 121 聲。建議把實際增量和對應的功課、日期一起保留，撤銷時按原操作回復。舊紀錄若無法辨認上一次操作，可引導使用「改數目」。以 20 → 10 聲驗收這條重現路徑。[起始設定與 20 聲](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/20-two-tens.png) · [重開後 20 聲](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/22-restart-20.png) · [撤銷後 19 聲](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/23-restart-undo-19.png)
2. **讓熄燈後的操作可預期。** 「輕點計數，長按開燈」約四秒後淡出，只剩右下角的燈。短點燈的位置會加一聲，長按才開燈。開啟木魚音效後，等量的點擊在亮屏有觸發音訊播放，熄燈期間只有計數增加。建議在燈旁保留低亮度的「長按開燈」，並讓燈的位置專供開燈操作。熄燈應沿用用戶原先選的音效設定。[剛熄燈](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/06-dark-first-hint.png) · [提示淡出](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/07-dark-after-hint.png) · [亮屏音訊取樣](../../output/lotus-counter-qa-0.3.7-2026-12-02/mixer-bright.txt) · [熄燈音訊取樣](../../output/lotus-counter-qa-0.3.7-2026-12-02/mixer-dark.txt)
3. **讓「今日」與「本座」一眼可分。** 第二座的回向頁顯示「這一座 3 聲」，關閉後中央顯示 121。建議在中央大數字旁標明「今日累計」，回向頁保留「這一座」。初次打開、讀數為 0 時，可用一行淡字提示「輕點畫面計數」，首次計數後收起。每日目標選項中的「—」可寫成「不設目標」，方便偏好單純計數的人辨認。[初開畫面](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/01-default-counter.png) · [今日 121 聲](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/12-day-before-second-finish.png) · [本座 3 聲](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/13-second-sitting.png)

工作區已有讓熄燈沿用音效設定、在燈下持續顯示「長按開燈」的修改。上述重現結果屬於目前官網 0.3.7，這兩項修改適合在下一個 APK 依同樣步驟複驗。

## 實測結果

| 路徑 | 觀察結果 |
| --- | --- |
| 念珠、快速連點、雙指 | 大面積計數區左右兩側都能點。先點 3 次，再左右交替點 104 次，送出事件的目標間隔為 95 毫秒，畫面為 107。接下來一點到 108，顯示「第 1 串圓滿」，再一點到 109，串內進度變成 1 / 108。三組雙指重疊觸控加了 6 聲，總數正好 115。[動畫到 108](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/03-108.png) · [下一串](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/04-109.png) · [觸控記錄](../../output/lotus-counter-qa-0.3.7-2026-12-02/count-and-round.txt) |
| 熄燈、結束本座、重開 | 熄燈後點計數區三次、點燈位置一次，長按開燈後 115 → 119。撤銷一次回到 118，按「結束本座」開出回向頁。短上滑時聲數維持 118。再點三次並長上滑，回向頁顯示「這一座 3 聲」，強制停止並重開後今日仍是 121 聲。[開燈後 119](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/09-after-relight-119.png) · [首座回向](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/11-first-sitting.png) · [重開後 121](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/14-reopened-121.png) |
| ×10、一字一下、顯示模式 | 一下 10 聲使 121 → 131，當次撤銷回到 121。「南無阿彌陀佛」一字一下，第五下仍是 121，第六下變成 122。切到木魚後一點變 123，切到蓮池試用再一點變 124，結束試用後仍是 124。[×10](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/18-step-10.png) · [五字時](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/24-byword-five.png) · [木魚](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/26-woodfish.png) · [蓮池試用](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/28-lotus-trial-count.png) |
| 補記與功課記錄 | 從「改數目」選昨天，按「＋108」保存。12/2 的今日數仍為 124。功課記錄顯示該佛號 12/1 為 108、12/2 為 124，本月為 232。另一佛號的 19 聲另列。點 12/1 也能在手帳當日看到 108 聲。[補記確認](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/33-yesterday-confirmation.png) · [功課記錄](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/34-practice-records.png) · [手帳](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/35-yesterday-journal.png) |
| 定時 | 選單列出 15、30、60 分鐘。選 15 分鐘有剩餘時間，取消後回到「定時」，當日聲數不變。另一次選 15 分鐘並熄燈，將模擬器時鐘暫時前移 16 分鐘，到點喚出回向頁，顯示該座 1 聲，今日總數維持 147。系統有新建音訊播放器的紀錄，測完已恢復時鐘。[開始定時](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/16-timer-running.png) · [到點回向](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/40-timer-expired-vow.png) · [時間與畫面讀數](../../output/lotus-counter-qa-0.3.7-2026-12-02/timer-expiry.txt) |
| 同名自定義功課 | 以「遍」建立測試功課並點到 2 遍，移除後再加入同名功課。畫面提示會沿用原單位，點「聲」仍保留「遍」。回到計數畫面仍為 2 遍。[重新加入提示](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/42-readding-custom-unit.png) · [回到計數畫面](../../output/lotus-counter-qa-0.3.7-2026-12-02/screenshots/43-readded-custom-unit.png) |

念珠的中央大字、完成一串的短提示，以及切換木魚或蓮池時數字不中斷，讓使用者可以維持自己的節奏。定時、結束本座與熄燈集中在底部，主畫面保有足夠的點擊空間。

音訊驗證依 Android 混音器的播放狀態，定時到點使用模擬器時鐘前移。真機的音色、震動、鎖屏定時與外接按鍵另需用實體裝置驗收。
