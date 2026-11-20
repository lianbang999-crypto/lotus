# 蓮寶・一分鐘功能演示

此資料夾保留獨立的一分鐘演示，原有 28 秒影片不變。

## 素材與重建

`timeline.json` 同時決定分鏡、字幕、章節與配樂。真實 Android 錄屏放在 `raw/`。
每段由 `clip`、`in`、`start/end` 指定，原速播放；只有明確的 `speed` 值會改速。
短素材不足的部分只保留尾格，不循環重演操作。
手帳段由 `prepare_clips.py` 把真實輸入畫面前 2.5 秒與保存結果剪接，原始片段保留；
結果畫面不足的秒數保留尾格。此段是剪輯演示，沒有把保存結果當成連續錄製的操作。
聽經段同樣剪接真實集數列表前 3 秒與播放器前 10 秒，保留原片。

執行 `sh build.sh`。需要 Python（Pillow、numpy）及 FFmpeg。
可用 `LOTUS_DEMO_PYTHON`、`FFMPEG`、`LOTUS_DEMO_FONT` 指定本機安裝。
`sh build.sh --prepare` 只輸出字幕和背景板，`sh build.sh --part 3` 只重做第四段。
`sh build.sh --verify` 對現有成片逐格解碼、檢測黑畫面與音量，並重新生成聯絡表。
`sh build.sh --assemble` 使用已存在的八段 `out/part-*.mp4`，僅重做配樂、合成和檢查。
配樂以兩次 loudnorm 測量與標準化至約 −14 LUFS；檢查結果留在 `verification.log`。

成品為 `lotus-demo-60.mp4`，附封面、字幕與每三秒一格的聯絡表。來源及授權見 `CREDITS`。
