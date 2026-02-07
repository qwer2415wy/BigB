# Video Workflow Automation Tool (PR Project)

本專案是一個基於 Windows 的 C++ 桌面應用程式，旨在自動化影片剪輯流程，解決重複性的「去頭去尾」與「素材合成」工作。

## 1. 專案概述 (Project Overview)

### 核心目標
*   **自動化剪切**：識別關鍵詞（"3, 2" / "3, 2, 1" 與 "掰掰" / "Bye Bye"）結合靜音偵測去除無效片段。
*   **動態合成**：自動疊加資訊欄 (Bar)，並串接預告、片頭、正片。
*   **高效能**：利用 C++ 與 NVIDIA NVENC 硬體加速。

## 2. 技術堆疊 (Technology Stack)

*   **語言**: C++ 17
*   **GUI 框架**: ImGui (Win32 + OpenGL)
*   **建置系統**: CMake
*   **核心依賴**:
    *   `ImGui`: GUI 與輸入互動 (以 submodule 方式管理)。
    *   `Whisper.cpp`: 語音識別 (STT)。
    *   `FFmpeg (CLI)`: 媒體處理與轉檔。
    *   `nlohmann/json`: 設定檔解析。
    *   `Media Foundation`: 影片長寬與旋轉資訊讀取 (Windows 內建)。

## 3. 快速開始 (Quick Start)

### 3.1 取得專案
```bash
git clone https://github.com/qwer2415wy/BigB.git
cd BigB
git submodule update --init --recursive
```

### 3.2 建置
```bash
cmake -S . -B build
cmake --build build --config Release
```

### 3.3 第一次啟動
* 程式會執行前置檢查，並在缺少時自動下載：
  * `FFmpeg` / `ffprobe`
  * `Whisper.cpp`
  * `Whisper base` 模型
* 若下載失敗，控制台會顯示手動安裝連結與提示。

## 4. 程式規範與標準 (Compliance Standards)

### 3.1 編碼規範
*   **命名慣例**: 
    *   類別名: `PascalCase` (例如: `CommandBuilder`)
    *   變數與函式名: `camelCase` (例如: `startKeywordTimestamp`)
    *   私有成員變數: `m_` 前綴 (例如: `m_actorManager`)
*   **資源管理**: 優先使用智慧指標 (`std::unique_ptr`, `std::shared_ptr`)，避免手動 `delete`。
*   **執行緒規範**: 長時間任務以背景執行緒處理，避免阻塞 GUI。

### 3.2 功能需求規範
*   **輸入控制**:
    *   必須驗證輸入檔案路徑是否存在。
    *   必須支援演員設定檔 (`actors.json`)。
*   **處理邏輯**:
    *   **開頭偵測**: 關鍵詞後第一個非靜音點 (-40dB 閾值)，向前回推 0.2s。
    *   **結尾偵測**: 以關鍵詞 "掰掰" 的起始點作為切點。
    *   **音量標準**: 強制使用 `loudnorm` filter (I=-16, TP=-1.5, LRA=11)。
*   **輸出規範**:
    *   容器: MP4
    *   編碼: H.264 (優先使用 `h264_nvenc`)
    *   解析度: 固定 1920x1080

## 5. 系統架構 (Architecture)

### 5.1 資料結構 - `actors.json`
```json
{
  "actors": [
    {
      "id": "actor_01",
      "name": "演員A",
      "assets": {
        "intro": "./assets/actor_a/intro.mp4",
        "bar": "./assets/actor_a/bar.png",
        "bar_type": "image" 
      }
    }
  ]
}
```

### 5.2 處理流程 (Pipeline)
1.  **音訊提取**: `ffmpeg -i main.mp4 -vn -acodec pcm_s16le -ar 16000 temp.wav`
2.  **語音轉文字**: `whisper.cpp` 分析時間戳。
3.  **靜音偵測**: `ffmpeg -i main.mp4 -af "silencedetect=noise=-40dB:d=0.2" -f null -`
4.  **指令構建**: `CommandBuilder` 生成 `filter_complex`。
5.  **渲染輸出**: `CreateProcessW` 執行 FFmpeg。

## 6. FFmpeg 指令範本

```bash
ffmpeg -y \
-i "TRAILER" \
-i "INTRO" \
-i "MAIN" \
-i "BAR" \
-filter_complex " \
    [2:v]trim=start=T_IN:end=T_OUT,setpts=PTS-STARTPTS,scale=1920:1080[main_v_cut]; \
    [2:a]atrim=start=T_IN:end=T_OUT,asetpts=PTS-STARTPTS[main_a_cut]; \
    [3:v]loop=loop=-1:size=32767:start=0[bar_looped]; \
    [main_v_cut][bar_looped]overlay=x=0:y=0:shortest=1[main_with_bar]; \
    [0:v]scale=1920:1080[trailer_v]; \
    [1:v]scale=1920:1080[intro_v]; \
    [trailer_v][0:a][intro_v][1:a][main_with_bar][main_a_cut]concat=n=3:v=1:a=1[v_concat][a_concat]; \
    [a_concat]loudnorm=I=-16:TP=-1.5:LRA=11[a_final] \
" \
-map "[v_concat]" -map "[a_final]" \
-c:v ENCODER -b:v 6M -pix_fmt yuv420p \
"OUTPUT.mp4"
```

## 7. 開發時程 (Roadmap)
*   **Phase 1**: 核心邏輯驗證 (Console App, Whisper.cpp 整合, Log 解析)。
*   **Phase 2**: 媒體處理實作 (CommandBuilder, NVENC 檢測)。
*   **Phase 3**: GUI 與設定檔整合 (Qt 6 UI, ActorManager)。
*   **Phase 4**: 優化與測試 (打包發布)。
*   **Future**:
    *   **Bar 標題自定義**: 支援在 GUI 輸入文字並動態渲染至 Bar 素材上方。
    *   **多語言辨識**: 支援 Whisper 辨識非中文/英文語系。
