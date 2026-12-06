# BigB — Automated Video Workflow Tool / 影片全自動化工具 / 動画ワークフロー自動化ツール

**Language / 語言 / 言語:** [English](#english) · [繁體中文](#繁體中文) · [日本語](#日本語)

> [!IMPORTANT]
> **Noncommercial use only / 僅限非商業使用 / 非商用に限ります**
> Licensed under the [PolyForm Noncommercial License 1.0.0](LICENSE). Commercial use is **not** permitted without separate written permission.

---

## English

BigB automates repetitive video-editing work. It uses Whisper speech recognition and FFmpeg to find the spoken cues at the start and end of a recording (a "3, 2, 1" countdown and a "bye bye" sign-off), combines them with silence detection to trim the dead parts, then assembles the preview, intro and main footage with an info bar overlay. NVIDIA NVENC hardware encoding is used when available.

### Features
- Keyword-based head/tail trimming (countdown and sign-off) plus silence detection
- Speech-to-text with [whisper.cpp](https://github.com/ggerganov/whisper.cpp)
- Automatic compositing: info bar overlay, preview + intro + main concatenation
- Actor profiles for per-person settings
- Checks for FFmpeg / Whisper on first launch and downloads what is missing
- NVENC hardware encoding when an NVIDIA GPU is present

### Two implementations
| Folder | Stack | Build |
|---|---|---|
| repository root (`src/main/java`) | Java 21, Swing GUI | `./gradlew run` |
| `C++/` | C++17, ImGui (Win32 + OpenGL) | CMake, see [`C++/README.md`](C++/README.md) |

```bash
git clone https://github.com/qwer2415wy/BigB.git
cd BigB
./gradlew run
```

### License
Free for **noncommercial** use (personal use, study, research, hobby projects, and the other purposes listed in the license) under the **PolyForm Noncommercial License 1.0.0**. You may **not** use this software for commercial purposes, including selling it, offering it as a paid or subscription service, or using it inside a for-profit business, without a separate written agreement. For commercial licensing, please contact the author through [GitHub](https://github.com/qwer2415wy).

Third-party components keep their own licenses: `nlohmann/json` (MIT) and `stb_image` (public domain / MIT) are bundled under `C++/include/`. FFmpeg, whisper.cpp and the Whisper models are downloaded separately at runtime and are governed by their own licenses.

---

## 繁體中文

BigB 是自動化影片剪輯流程的工具。它利用 Whisper 語音辨識與 FFmpeg，找出錄影開頭與結尾的口語提示（「3、2、1」倒數與「掰掰」），再結合靜音偵測剪掉無效片段，最後把預告、片頭與正片合成，並疊加資訊欄。若有 NVIDIA 顯卡，會使用 NVENC 硬體編碼加速。

### 功能
- 以關鍵詞（倒數、結尾道別）加靜音偵測，自動去頭去尾
- 使用 [whisper.cpp](https://github.com/ggerganov/whisper.cpp) 做語音轉文字
- 自動合成：疊加資訊欄、串接預告 + 片頭 + 正片
- 演員設定檔，可針對不同人物保存各自的設定
- 首次啟動會檢查 FFmpeg / Whisper，缺少時自動下載
- 偵測到 NVIDIA 顯卡時使用 NVENC 硬體編碼

### 兩種實作
| 資料夾 | 技術 | 建置 |
|---|---|---|
| 專案根目錄（`src/main/java`） | Java 21、Swing 介面 | `./gradlew run` |
| `C++/` | C++17、ImGui（Win32 + OpenGL） | CMake，見 [`C++/README.md`](C++/README.md) |

```bash
git clone https://github.com/qwer2415wy/BigB.git
cd BigB
./gradlew run
```

### 授權
本專案採用 **PolyForm Noncommercial License 1.0.0**，僅限**非商業**用途（個人使用、學習、研究、興趣專案，以及授權條款所列的其他用途）。**未經作者另行書面同意，不得用於商業用途**，包含販售、作為付費或訂閱服務提供，或在營利事業內部使用。商業授權請透過 [GitHub](https://github.com/qwer2415wy) 聯絡作者。

第三方元件維持各自的授權：`C++/include/` 內附的 `nlohmann/json`（MIT）與 `stb_image`（公有領域 / MIT）。FFmpeg、whisper.cpp 與 Whisper 模型是在執行時另外下載，各自適用其授權條款。

---

## 日本語

BigB は動画編集の繰り返し作業を自動化するツールです。Whisper の音声認識と FFmpeg を使って、収録の冒頭と末尾にある発話の合図（「3、2、1」のカウントダウンと「バイバイ」の締め）を検出し、無音検出と組み合わせて不要な部分をカットします。その後、予告・オープニング・本編を連結し、情報バーを重ねて合成します。NVIDIA GPU があれば NVENC によるハードウェアエンコードを使用します。

### 機能
- キーワード（カウントダウンと締めの挨拶）と無音検出による頭・尻の自動カット
- [whisper.cpp](https://github.com/ggerganov/whisper.cpp) による音声のテキスト化
- 自動合成：情報バーの重ね合わせ、予告 + オープニング + 本編の連結
- 出演者ごとの設定を保存できるプロファイル
- 初回起動時に FFmpeg / Whisper を確認し、不足分を自動ダウンロード
- NVIDIA GPU 検出時は NVENC によるハードウェアエンコード

### 2 つの実装
| フォルダ | 技術 | ビルド |
|---|---|---|
| リポジトリ直下（`src/main/java`） | Java 21、Swing GUI | `./gradlew run` |
| `C++/` | C++17、ImGui（Win32 + OpenGL） | CMake。[`C++/README.md`](C++/README.md) を参照 |

```bash
git clone https://github.com/qwer2415wy/BigB.git
cd BigB
./gradlew run
```

### ライセンス
本ソフトウェアは **PolyForm Noncommercial License 1.0.0** のもと、**非商用**の目的（個人利用、学習、研究、趣味のプロジェクト、およびライセンスに定める その他の目的）に限り無償で利用できます。作者との別途の書面による合意なしに、**商用目的での利用はできません**。これには、販売、有料またはサブスクリプション形式でのサービス提供、営利企業内での利用が含まれます。商用ライセンスについては [GitHub](https://github.com/qwer2415wy) から作者にご連絡ください。

第三者のコンポーネントはそれぞれのライセンスに従います。`C++/include/` に同梱している `nlohmann/json`（MIT）と `stb_image`（パブリックドメイン / MIT）が該当します。FFmpeg、whisper.cpp、Whisper モデルは実行時に別途ダウンロードされ、それぞれのライセンスが適用されます。
