<div id="top"></div>

<h1>LocalCompanionMini</h1>

<p align="center"><strong>Android 向けの軽量なローカル LLM チャットです。Windows 版 LocalCompanion の小さい兄弟であり、WinUI アプリの移植ではありません。</strong></p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="License"></a>
</p>

## 使用技術一覧

<p>
  <img src="https://img.shields.io/badge/-Kotlin-7F52FF.svg?logo=kotlin&style=for-the-badge&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/-Jetpack_Compose-4285F4.svg?logo=jetpackcompose&style=for-the-badge&logoColor=white" alt="Jetpack Compose">
  <img src="https://img.shields.io/badge/-llama.cpp-000000.svg?style=for-the-badge" alt="llama.cpp">
</p>

## LocalCompanionMini とは

Windows 向け [LocalCompanion](https://github.com/sin99999/LocalCompanion) と同じ「端末内の GGUF で話す」方向の、Android 向けアプリです。現在のビルドでは VOICEVOX・画像認識・Windows とのデータ同期はまだ入っていません。

現在の機能は次のとおりです。

- 端末内の GGUF とチャットします。生成は止められます。
- キャラクターを追加・編集できます（名前と性格文）。会話はキャラクターごとに保存します。新しい会話と履歴の切り替えができます。
- 規定モデル（Gemma 4 E2B QAT）を Wi-Fi 確認のうえ取得します。
- 端末のダウンロードフォルダなどから、Hugging Face で取得した GGUF を取り込んでモデルとして選べます。
- 返答を Android 標準の音声で読み上げられます（設定で切り替え）。
- 返答の前にモデルが考える時間（推論）を、設定でオン／オフできます。オフの方が速く終わります。考えた内容やチャンネルタグは画面に出しません。
- 温度・top-k・top-p・コンテキスト・返答の上限を設定できます。標準に戻すボタンがあります。生成は CPU です。

[トップへ](#top)

## 動作条件

- Android 8.0（API 26）以降を想定しています。開発時の確認端末は Pixel 8 Pro です（他機種は未確認です）。
- 規定モデル Gemma 4 E2B QAT（GGUF、約 3.4GB）を、Wi-Fi 確認のあとアプリ内へ取得します。APK にはモデルを入れていません。
- 未知のアプリのインストール許可が必要です（USB のファイル転送で APK をコピーして入れます）。

[トップへ](#top)

## 制限事項

- 推論は CPU のみです（OpenMP と KleidiAI を使った arm64 向け最適化。生成はおおよそ 4 スレッド、プロンプト処理はおおよそ 6 スレッド）。NVIDIA CUDA は Pixel に存在せず、Tensor の NPU も llama.cpp からは使いません。Mali GPU の Vulkan は、画面を消したときに止まる報告があるため入れていません。全コアを使うと遅くなることがあります。
- キャラクターの育てる・Web 検索・マイク入力・RAG は、仕様は決まっていますが、このビルドにはまだ入っていません。
- 読み上げは Android 標準の音声です。VOICEVOX ではありません。
- `n_ctx` は 2048 です。本家 Windows 版より履歴は短くなります。

[トップへ](#top)

## ソースから APK を作る

Android SDK と NDK `27.2.12479018` がある PC で、次を実行します。

```text
gradlew.bat assembleDebug
```

成果物は `app/build/outputs/apk/debug/app-debug.apk` です。ビルドが通ったことは、端末で遊べることではありません。

開発中の確認は、Windows 版 LocalCompanion と同じく「レビュー → テスト → 渡す → 実機で見る」です。PC では `scripts/ship-debug.ps1` が公開前チェック・JVM 単体テスト・debug APK 作成を行い、`-PhoneName` または環境変数 `ANDROID_MTP_PHONE_NAME` を指定すると、つながっている端末のダウンロードフォルダへ時刻付きのファイル名でコピーします。実機上の会話は、そのファイルを入れて操作するまで未確認です。

[トップへ](#top)

## ライセンス

MIT です。詳細は [LICENSE](LICENSE) と [THIRD-PARTY.md](THIRD-PARTY.md) を読んでください。
