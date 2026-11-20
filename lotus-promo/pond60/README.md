# 放生池一分钟实际游玩

执行 `sh build.sh` 重建，支持 `--prepare`、`--part N`（从0开始）、`--assemble`、`--verify`。
需要 Python (Pillow/numpy)、FFmpeg，可通过 LOTUS_DEMO_PYTHON、FFMPEG、LOTUS_DEMO_FONT 指定。

时间轴 `timeline.json` 决定文字、录屏入点、长短、同步裁切与音乐。
视频保留原速，除非时间轴明示 speed；不足时仅保留尾帧，不循环伪造操作。

成片 `lotus-pond-60-zh-CN.mp4`，附SRT、封面、TREATMENT、CREDITS、QA与画面总览。
原始模拟器视频在raw/，不改动App源码或用户的其他数据。
