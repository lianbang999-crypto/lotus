# 離線聽寫：在手機上把錄音變成字

2026-12-09。接續 docs/MEMORY-VOICE.md「還沒做」裡的一條：**斷網就不能說話**。手機自己的辨識器
（`core/Listener`）在多數國內手機上不能用，剩下的那條路是把錄音送到服務的 SenseVoice，沒有網路
就什麼也沒有。這一份寫這次怎麼補上、量到的數字，以及**還沒驗過的部分**。

決定要不要留下這個依賴，是用戶的事，不是我的：下面「代價」那一節就是為了讓這個決定有數字可依。

## 現在的語音路

一條路，`core/Ear`（`Ear` 的 KDoc 是權威）：

1. **手機自己的辨識器**（`core/Listener`）：字即時出現，什麼都不經過我們。
2. **語音包**（新）：手機上的 SenseVoice，`core/SherpaVoice`。**不需要錄音同意**——
   `RecordingConsent` 問的是「錄音可不可以送出去」，這一段不送。
3. **服務的 SenseVoice**（`transcribe`）：要同意，要網路。

裝了語音包之後，第 3 步不會再發生：手機上讀不出來就是這一次沒聽到（`Heard.Failed`）。沒有問過
用戶，就不把他剛說的話送出去。沒裝語音包的手機，第 1、3 步和從前一模一樣。

## 用什麼

- **sherpa-onnx 2.0.4**（k2-fsa，Apache-2.0）。官方的 GitHub releases 是它 Android 版唯一的出處，
  Maven Central 上沒有（搜到的 `com.bihe0832.android:lib-sherpa-onnx` 是第三方轉包，不用）。
  `settings.gradle.kts` 裡一個 ivy repository 指著它的 releases，`gradle/libs.versions.toml`
  釘住版本，Gradle 像對待任何依賴一樣快取它。**網路上流傳的 1.13.6 / PyPI 2.0.3 對不上**，版本號
  以 releases 頁為準（2026-12-09 當天發的就是 2.0.4）。
  用 `sherpa-onnx-static-link-onnxruntime-2.0.4.aar`：onnxruntime 靜態連進去，一個 `.so` 而不是兩個，
  arm64 省下約 2.7 MB。
- **模型**：`sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17`，和服務上那個
  `FunAudioLLM/SenseVoiceSmall`（`server/src/rules.ts` 的 `LISTEN_MODEL`）是同一個模型，所以線上線下
  聽到的是同一套字，帶標點，中英日韓粵都認得。

## 代價（量到的）

| | 大小 |
|---|---|
| `libsherpa-onnx-jni.so` arm64-v8a | 26.53 MB 解開後，APK 裡壓縮後 **9.82 MB** |
| 同上 armeabi-v7a | 18.06 MB / 壓縮後 **8.83 MB** |
| 同上 x86_64 | 29.83 MB / 壓縮後 **10.90 MB** |
| **site release APK** | 19.32 MB（0.3.9）→ **48.82 MB**，多 29.5 MB |
| 模型 `model.int8.onnx` | 239.2 MB（在手機上） |
| `tokens.txt` | 0.32 MB |
| 下載包（gzip 之後） | **160.2 MB**（模型 160.1 + tokens 0.1），手機上 239.5 MB |

**原生庫一定在 APK 裡，不能做成下載包**，兩個原因：

1. sherpa-onnx 的 `OfflineRecognizer` 類別在靜態區塊裡呼叫 `System.loadLibrary("sherpa-onnx-jni")`，
   那只找得到 APK 安裝時放好的目錄。下載到 app 私有目錄再 `System.load()` 之後，它那一行照樣會丟
   `UnsatisfiedLinkError`。要繞過去只有兩條：反射改 classloader 的 `nativeLibraryDirectories`
   （新版 Android 擋），或把它那幾百行 Kotlin API 抄進我們的源碼再改掉那一行（C++ 用欄位名反射讀
   config，抄錯一個欄位就是原生崩潰，而且每次升版都要重抄）。兩條都不值得。
2. Google Play 的政策明文禁止 app 從 Play 以外的地方下載可執行碼（`.so` 就在它列舉的例子裡）。
   site 版自己更新 APK 沒這個問題，但那樣兩個 build 就得走兩條完全不同的路。

所以：**庫在 APK 裡，模型是下載包**。`packaging { jniLibs { useLegacyPackaging = true } }` 讓庫在 APK
裡是壓縮的（下載小三倍，裝好之後手機上多一份解開的）；site 版是用流量下載又會自己更新的，下載大小
最要緊。`abiFilters` 留 arm64-v8a、armeabi-v7a、x86_64，去掉 x86：**帶原生碼的 APK 只裝得上它有的
ABI**，少一個就是某些手機裝不上現在裝得上的 app，所以 32 位 ARM 不能拿掉。

### 想小一點的話，三個可以拉的桿

1. **只留 arm64-v8a**：APK 小 19.7 MB（變成約 29 MB），但 32 位手機**連裝都裝不上**
   （`INSTALL_FAILED_NO_MATCHING_ABIS`），會擋到現在就裝著的人。不建議。
2. **拿掉 x86_64**：小 10.9 MB（變成約 38 MB），代價是 Intel Mac／PC 上的模擬器裝不上。
3. **換小模型**：量過的替代品 `sherpa-onnx-zipformer-ctc-small-zh-int8-2025-07-16`，模型
   62.7 MB（SenseVoice 是 239.2 MB），只認普通話、沒有標點、和服務上的不是同一套字。
   換的話 app 要改 `SherpaVoice` 的 config，包要重做重傳。
4. **整個不要**：刪掉 `core/SherpaVoice.kt`、`core/VoicePack.kt`、`core/LocalVoice.kt`、
   設定裡那一列、`libs.versions.toml` 和 `settings.gradle.kts` 裡的兩段，APK 回到原來的大小。

## 下載包怎麼做、怎麼放

走經書包同一條路（`corpus/BookPacks`、`tools/corpus/make_packs.py`、`server/scripts/publish-books.sh`）：
每個檔案各自 gzip，名字帶著內容的 SHA-256 前 16 位，所以一個發出去的名字永遠對著同一份檔案；
`voice.json` 列出大小和雜湊，app 在**每一個位元組落地之前**都對得上才算數
（`core/VoicePack`）。沒有全部下載完，手機上就什麼都沒有。

```sh
curl -L -o sense-voice.tar.bz2 \
  https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17.tar.bz2
tar xjf sense-voice.tar.bz2
python3 -I tools/voice/make_voice_pack.py \
  --model sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17 --out build/voice
sh server/scripts/publish-voice.sh build/voice   # 要 R2 憑證；voice.json 最後上傳
```

服務上多一條 `/v1/voice/<name>`（`server/src/index.ts` 的 `voice()`），和 `/v1/books/` 一樣是公開、
可快取的，物件放在同一個 bucket 的 `voice/` 下。**上傳那一步要用戶自己的 R2 憑證，我沒有跑。**
在那之前 app 的設定裡只會看到「連上網路才看得到」。

## 設定裡怎麼呈現

設定 › 蓮寶，在「錄音轉文字」下面一列「離線聽寫」，照「下載經書」的樣子：
一行字說有多大、裝了會怎樣，一個下載的圖示；下載中可以停（沒下載完就什麼都不留）；
裝好了顯示佔多少、可以刪（刪之前問一次）。**免費，不扣積分**——語音是現有的功能，不是加值服務
（AGENTS.md：「What the app has today is free」）。沒有「更準確」之類的話，沒有推銷，
也**不是第二個隱私開關**：蓮寶只有 `knowsMe` 一個。

## 記憶體

模型在記憶體裡約 239 MB。所以辨識器是**第一次用才建、最後一次用完 60 秒後放掉**
（`SherpaVoice.IDLE_MS`）：一段語音對話的來回還握著它，談完就把記憶體還給手機。
代價是隔了一陣子的第一句要等模型讀進來。

## 還沒做、只有真機能驗

- **真人說整段中文**：模擬器沒有麥克風。從錄音到出字這一整段，一定要用戶拿手機試。
- **一句話要多久**：中階手機上 SenseVoice 的實際速度沒有量過（`Ear.HERE_MS` 現在給 90 秒，
  是上限不是預期）。
- **記憶體夠不夠**：3–4 GB 的手機上，239 MB 的模型會不會讓系統把 app 殺掉，只有真機知道。
- **下載中斷不能續傳**：170 MB 斷在一半就要重來。經書包也是這樣，但經書包只有幾 MB。
  要續傳得先把壓縮檔整個落地再解開，那會多佔一倍的空間，所以這次沒做。
- **開口打斷還是只給有回音消除器的手機**。sherpa-onnx 帶 Silero VAD（`silero_vad.int8.onnx`，
  0.21 MB），理論上可以讓沒有 `AcousticEchoCanceler` 的手機也用開口打斷：VAD 判斷的是「這是不是
  人聲」，比 `Recorder.untilSpoken` 現在的能量門檻準。但沒有回音消除器的手機上，從麥克風進來的
  就有蓮寶自己的聲音，VAD 只會更確定「有人在說話」——**真正的問題是回音，不是判斷**。
  要真的做，得在手機上做回音消除（WebRTC AEC3 之類），那是另一個原生依賴。
  **沒有在真機上驗過回音之前不開**，所以這一批沒有做，語音包裡也沒有放 VAD 的檔案。

## 不做

- LiveKit / Pipecat：四條理由沒變（docs/MEMORY-VOICE.md「語音第二步」）。它們的 agent 迴圈只跑在
  Python 伺服器上，而蓮寶的工具和手帳都在手機裡。
- 把語音包做成要花積分的東西。
- 在手機上做語音合成（sherpa-onnx 也有）：朗讀用手機自己的 TTS 就夠，再多幾十 MB 不值得。
