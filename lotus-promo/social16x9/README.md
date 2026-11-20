# 莲宝 · 横版字幕实录

两支各60秒的简体影片，1920×1080、16:9、30fps。使用Lemo-Opuscar「字幕新闻」的温和产品实录改编；大字短句、关键词衬底、动作开场、真实操作近景，静音也能理解内容。

- `lotus-pond-social-60-zh-CN.mp4`：放生池。
- `lotus-ledger-social-60-zh-CN.mp4`：功过格。
- `pond.json` / `ledger.json`：原片时间、裁切、字幕及同帧特写。
- `*-poster.jpg`、`*-contact-sheet.jpg`、`*-QA.md`：封面和检查记录。
- `*.srt`：与画面同源的简体字幕。
- `CREDITS`：项目素材、字体许可与原创声音说明。

在本目录执行 `sh build.sh` 可重建两片。`sh build.sh pond --part 10` 只渲染一镜；`sh build.sh ledger --assemble` 用已有分镜重合成；`--verify` 完整解码和测量。

依赖已有FFmpeg 7+、Python Pillow和numpy，可用 `FFMPEG`、`LOTUS_DEMO_PYTHON` 指定。原始录屏保留于相邻的 `pond60/raw/` 和 `ledger60/raw/`，字体及OFL许可保留于 `experience60/fonts/`。将工程移到别处时，保留整个 `lotus-promo` 目录。

两片是已录制实际界面的演示；未发布到任何社交平台，不对传播效果作保证。
