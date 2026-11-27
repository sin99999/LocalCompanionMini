# 第三者コンポーネント

このアプリは次のソフトウェアを同梱またはビルド時に取り込みます。

## llama.cpp

- 場所: `third_party/llama.cpp`
- タグ: `b10720`（`third_party/LLAMA_CPP_PIN.txt`）
- ライセンス: MIT（上流リポジトリに従います）
- 出典: https://github.com/ggml-org/llama.cpp

## KleidiAI

arm64 向け CPU カーネルです。ビルド時に Arm の配布物を取り込みます。CUDA ではありません。

- ライセンス: Apache License 2.0
- 出典: https://github.com/ARM-software/kleidiai

## アプリアイコン

ランチャーアイコンは Windows 版 LocalCompanion の `Assets/AppIcon.ico` を流用しています。

## Gemma 4 E2B QAT（既定モデル）

アプリの APK には GGUF を同梱しません。初回起動後に、利用者が Wi-Fi 確認のうえ Hugging Face から取得します。

- リポジトリ: https://huggingface.co/google/gemma-4-E2B-it-qat-q4_0-gguf
- ファイル名: `gemma-4-E2B_q4_0-it.gguf`
- 利用条件は上流（Gemma ライセンス）に従ってください。
