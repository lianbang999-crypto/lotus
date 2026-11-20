# 莲宝 · 一分钟记录功过格

这份制作工程使用实际 Android 操作录屏。原片在 `raw/`，`timeline.json` 统一决定分镜、字幕和配乐。字幕为简体中文，示例文字是虚构的功能演示。

执行 `sh build.sh`。可用 `FFMPEG`、`LOTUS_DEMO_PYTHON` 指定已有工具；依赖 Python Pillow、numpy 及 FFmpeg 7+。

- `sh build.sh --prepare`：只生成版式与字幕。
- `sh build.sh --part 2`：只生成第3段（从0计数）。
- `sh build.sh --assemble`：复用分段视频，重做合成和检查。
- `sh build.sh --verify`：完整解码、黑画面和响度检查，生成联系表。

画面从原片按 in-point 取出，必要时只保留最后一帧，不循环重演动作。同步细节放大窗也来自同一帧裁切，不重绘 UI。较短素材与分镜不符时，先核对并改时间轴。

最终文件为 `lotus-ledger-60-zh-CN.mp4`，附 SRT、poster.jpg、contact-sheet.jpg、QA.md、verification.log、TREATMENT.md 和 CREDITS。
