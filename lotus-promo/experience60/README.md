# 莲宝：一分钟简体实际使用体验

`timeline.json` 决定情境、说明、操作提示、字幕、章节与录屏起点。真实简体 App 录屏放在 `raw/`。

`focus` 可配置来自同一录屏的裁切放大：`rect: [x,y,w,h]` 为原录屏像素；`from`、`to` 是本段秒数；`caption` 为简体提示。`focuses` 数组可依时段切换多个真实裁切，`focus_caption` 为整段共同提示。窗口位置统一在左下，只在有效时段显示，避免与完整手机画面重叠。短片不足时只停留尾格，不循环伪造动作。

首页与结尾由简体首页真实截图制成静态片；无文字的池塘片段复用上一版原录屏，其余界面重新录制。手帐剪接真实输入与已保存结果；听经剪接真实选集与播放器、原文画面。`prepare_clips.py` 保留这些剪接的可重建步骤。

运行 `sh build.sh` 生成全部影片；`--part 3` 仅渲染第四段；`--assemble` 合并已存在片段；`--prepare` 仅生成版型与字幕；`--verify` 核对已有影片。Python 需 Pillow、numpy，另需 FFmpeg。可用 FFMPEG、LOTUS_DEMO_PYTHON、LOTUS_DEMO_FONT 指定现有工具。

输出 `lotus-experience-60-zh-CN.mp4`、字幕、封面、画面总览和验证日志。原先繁体版保持在相邻 `demo60/`。
