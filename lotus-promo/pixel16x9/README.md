# 莲宝 · 像素小人导览版

两支简体中文、60秒、1920×1080（16:9）、30fps演示片，全部App界面来自真实Android模拟器操作。

- `lotus-pond-pixel-60-zh-CN.mp4`：从功课入口到点桶、拖鱼、撒食、水面和地图。
- `lotus-ledger-pixel-60-zh-CN.mp4`：从功课入口到放豆、写入示例、保存回看、翻色和容器切换。
- 同名 `.srt`：从各自JSON字幕时间轴生成。
- `pond-poster.jpg`、`ledger-poster.jpg`：实际成片封面。
- `pond-contact-sheet.jpg`、`ledger-contact-sheet.jpg`：每2秒联系表。
- `pond-QA.md`、`ledger-QA.md` 和对应 `*-verification.log`：格式、全片解码、黑帧及响度记录。
- `mascot-sheet.png`、`mascot-palette.json`、`mascot.py`：原创像素角色预览、配色和源码。
- `TREATMENT.md`、`CREDITS`：制作方向、原风格改编边界、六维差异核对与素材许可记录。

## 重建

在本目录执行 `sh build.sh`，会依次重建两片。依赖已安装的Python（Pillow、numpy）和FFmpeg（libx264、AAC）。本机默认工具位置写在脚本内；可用 `LOTUS_DEMO_PYTHON` 指定Python、`FFMPEG` 指定FFmpeg。`LIB`只记录风格库位置，成片不依赖上游demo资产或代码。

```sh
sh build.sh pond
sh build.sh ledger
sh build.sh pond --part 0
sh build.sh ledger --assemble
sh build.sh pond --verify
```

`--part`从0编号；只重建一段。`--assemble`复用已有分段，重做导览动画、配乐与最终合成。`--verify`检查已有成片并更新封面、联系表和QA记录。完整重建需要保留 `out/` 之外的所有源码与JSON；仅合成时还需已有分段。

原片和字体通过相邻目录引用。复制工程时，建议保留整个 `lotus-promo` 目录；至少保持以下结构：

```text
lotus-promo/
  pixel16x9/                 # 本目录：脚本、角色、JSON
  pond60/raw/               # 放生池原录屏
  ledger60/raw/             # 功过格原录屏
  experience60/fonts/NotoSansCJK-Regular.ttc
  pond60/fonts/OFL.txt
  ledger60/fonts/OFL.txt
```

`pond.json`、`ledger.json`列出源时间、裁切、同帧特写、字幕、章节和角色姿态。改变文案后需重建字幕及导览层；改源时间或裁切后需重建相应分段。

## 导览角色与真实操作

`mascot-palette.json` 中 `film_only: true` 表示小人只属于影片导览层。角色站在编辑层玻璃字幕签边，观察、指向或等候；没有植入App，不替用户放鱼、放豆、输入或保存。界面内的实际触点来自原录屏；没有新增假光标或假UI结果。两句记录文字均以“示例”标明，为虚构功能演示。

这是 `living-screencast` 的实录改编。原风格的全UI重绘、DOM边缘角色定位及角色触发软件动作，因用户要求真实体验而没有采用；其余像素导览与中性章节语法在独立制作中使用。上游示例只在treatment之后用于差异核对。

## 核对范围

工具检查会完整解码、核对时长和帧率、测量无意黑帧与响度，并生成联系表；这些不能代替人工有声通看。当前QA明确保留“未完成人工有声通看”的限制。关键动作条和文字特写供视觉复核；只有确认真实输入、保存结果、翻色、拖动起终点及角色安全区后，才可在报告中称相应项目通过。
