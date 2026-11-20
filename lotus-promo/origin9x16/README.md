# 莲宝 · 9:16功能缘起片

两支各60秒，1080×1920、9:16、30fps、简体字幕。继续像素莲宝导览风，用“原文依据 → 我们的设计想法 → 实际使用”解释为什么设计功过格和放生池。

- `lotus-ledger-origin-60-zh-CN.mp4`：一碗豆与一份自己的记录。
- `lotus-pond-origin-60-zh-CN.mp4`：从“普护物命”到画中的小池。
- `SOURCES.json`：两段印光法师原文、书目、段落、字符位置、上下文及校验值。
- `ledger.json` / `pond.json`：字幕、原文卡、设计说明、真实录屏区间与裁切。
- `*-poster.jpg`、`*.srt`、`*-contact-sheet.jpg`、`*-QA.md`：封面、字幕及检查记录。
- `TREATMENT.md`、`CREDITS`：制作意图、素材和许可。

执行 `sh build.sh` 可重建两支影片。也可用 `sh build.sh pond --part 6` 重做一镜，`--assemble` 复用分镜重新合成，`--verify` 检查成片，`--preview 8` 输出指定时间的静帧。

依赖已有FFmpeg 7+和Python Pillow、numpy，可用FFMPEG与LOTUS_DEMO_PYTHON指定本机工具。移动工程时保留整个`lotus-promo`目录：原片、像素角色源码、字体及OFL许可都在相邻目录。

App界面与操作均来自实录。小人是影片导览动画，设计说明另署“我们的设计”，原文卡标为“印光法师 · 原文”。完整解码与抽帧检查的结果在QA中；没有将其称为人工有声通看。文件没有发布到任何社交平台。
