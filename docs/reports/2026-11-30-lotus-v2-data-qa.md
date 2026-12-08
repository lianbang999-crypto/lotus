# 蓮寶 0.3.7 資料流程複測

2026-11-30，紐約時間。兩臺獨立的 Android 15（API 35）模擬器均新裝官網 **0.3.7（版本碼 20）**，裝置內 APK 雜湊與官網一致。測試使用 App 畫面、Android 檔案和照片選擇器，以及自行建立的測試資料。[官網發行資訊](https://lotus-api.foyue.org/v1/app/release.json) · [來源機安裝](../../output/lotus-data-qa-0.3.7-2026-11-30/source-install.txt) · [還原機安裝](../../output/lotus-data-qa-0.3.7-2026-11-30/destination-install.txt)

## 實測結果

| 路徑 | 結果 |
| --- | --- |
| 從單次重複待辦起改 | **通過。** 建立從 11/30 開始的每天待辦，打開 12/2 那次改名並移到 12/4。保存前顯示「12月2日起改，之前的日子不變」。12/1 仍有舊待辦，12/2 和 12/3 的日期抽屜是空的，12/4 顯示新待辦。另從匯出 ZIP 的資料庫副本確認舊規則在 12/1 結束，新規則自 12/4 起算。[保存前](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/03-repeat-split-preview.png) · [12/2](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/04-repeat-after-split.png) · [12/1](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/05-repeat-old-occurrence.png) · [12/3](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/06-repeat-gap.png) · [12/4](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/07-repeat-new-occurrence.png) |
| 日記草稿遇到 App 被關閉 | **文字和照片通過，日期有問題。** 從 11/30 新增日記，把日期改成 11/29，留測試文字和一張照片，停留片刻後強制停止 App。重新從 11/30 開啟日記，可以看到「帶回了上次沒保存的字」，文字和照片都在，日期卻回到 11/30。重新選 11/29 再保存，日記成功寫到該日。[關閉前](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/10-diary-before-kill.png) · [草稿找回後](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/11-diary-recovered.png) · [重選日期後保存](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/12-diary-saved-on-target-day.png) |
| TXT 與 EPUB 經書匯入 | **通過。** TXT 的首句序言保留在「卷首」，其後兩章都列在書頁。EPUB 的加號路徑 `text/section+one.xhtml` 與普通路徑 `text/section-two.xhtml` 兩章都能從目錄開到正文。[TXT 卷首](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/14-txt-preface.png) · [EPUB 加號章節](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/16-epub-plus-body.png) · [EPUB 普通章節](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/17-epub-plain-body.png) |
| 匯出 ZIP 與換機還原 | **通過。** 來源機匯出 3 條手帳記錄和 2 本自加書。檢查 ZIP 與其中資料庫副本均可讀，日記照片與原檔逐位元一致。第二臺模擬器只接收該 ZIP，從 App 確認恢復後，11/29 的日記帶回文字及可放大的原圖，12/4 的重複待辦可開啟，兩本書都回到「我的書」。[匯出結果](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/19-source-backup-exported.png) · [ZIP 核對](../../output/lotus-data-qa-0.3.7-2026-11-30/backup-audit.txt) · [恢復確認](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/21-restore-confirmation.png) · [還原後照片](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/25-destination-restored-photo.png) · [還原後待辦](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/26-destination-repeat.png) · [還原後書架](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/27-destination-own-books.png) |
| 誤選普通 ZIP | **通過。** 還原後再選一個只有文字檔的普通 ZIP，App 顯示「這不是蓮寶的備份檔」，停在備份頁。回閱讀仍可打開已還原的 TXT 卷首和 EPUB 加號章節。[拒絕提示](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/28-invalid-zip-rejected.png) · [重新開 TXT](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/30-restored-txt-body.png) · [重新開 EPUB](../../output/lotus-data-qa-0.3.7-2026-11-30/screenshots/31-restored-epub-body.png) |

## 優先改進

**P2　日記草稿應保留已選日期。** 草稿恢復時日期回到原值，直接按保存容易把日記記到另一日。建議把選過的日期和文字、照片一起存入草稿。舊草稿缺少日期欄位時沿用原開啟日。驗收用同一個 11/30 改 11/29 的流程，在強制停止 App 後重新打開，確認標題日期仍是 11/29，直接保存後也出現在 11/29。

本輪覆蓋模擬器上的本機小型資料集。大量照片與大型備份、對話附件、跨版本和真機相容性留待另測。
