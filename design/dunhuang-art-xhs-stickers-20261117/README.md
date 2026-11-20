# 敦煌善行・供養

2026-11-17，依使用者指定的小紅書「敦煌畫院」（dunhuangart）素材製作的首輪三張試稿。

| 貼紙 | 直接參考原帖 | 原帖自述 |
|---|---|---|
| 持盞供養 | https://www.xiaohongshu.com/explore/6ae32574000000001a0313a6 | 臨摹莫高窟第9窟，晚唐 |
| 托盤供養 | https://www.xiaohongshu.com/explore/6acdf0b7000000000100adae | 臨摹莫高窟第130窟，盛唐 |
| 燃燈供養 | https://www.xiaohongshu.com/explore/6ab78b2f0000000018004514 | 臨摹莫高窟第220窟，初唐 |

逐張實際打開原帖、閱讀說明、查看畫面後，以該帖畫面作內建 image_gen 直接參考。保留人物特徵、持物與相互位置，刪除背景、標記與詩文，再簡化裝飾。色彩改用更飽和的朱砂、石青、石綠與土黃，並非文物原色復原。

- `individual/`：512×512 透明 PNG。
- `individual-192/`：192×192 透明 PNG。
- `source/`：內建 image_gen 的選用原始圖；未採用版本在 `iterations/`。
- `preview/overview.png`、`overview-dark.png`：白底與深色底評看。
- `preview/size-check.png`：23、46、92px 的白底與深色底對照。
- `sources.json`、`RESEARCH.md`：原帖、窟號、觀察內容與不確定處。
- `prompts.json`、`provenance.json`：完整生成提示詞及來源檔記錄。
- `verification.json`、`qa-visual.json`：導出檢查與目視評語。

這是本地評看的 AI 簡化改編試稿，非畫院授權作品。兩張半身人物與一張多人場景的細節密度不同，暫不視為已統一完成的月曆小圖；23px 下供器、手指、珠飾不清楚，還要依實際放置尺寸簡化。未接入 App，也未在 Android 模擬器或真機驗證。

這批專門使用敦煌畫院的三篇原帖。此前依敦煌研究院壁畫生成的其他稿件另目錄保留為色彩探索，不混入本包。
