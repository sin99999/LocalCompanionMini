<div id="top"></div>

<h1>LocalCompanionMini</h1>

<p align="center"><strong>Windows 版 LocalCompanion にスマートフォンから接続して会話できる、Android 向けの軽量クライアントです。</strong></p>

<p align="center">
  <a href="https://github.com/sin99999/LocalCompanionMini/actions/workflows/ci.yml"><img src="https://github.com/sin99999/LocalCompanionMini/actions/workflows/ci.yml/badge.svg" alt="Build and test"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="License"></a>
  <a href="https://github.com/sin99999/LocalCompanionMini/releases"><img src="https://img.shields.io/github/v/release/sin99999/LocalCompanionMini?label=release" alt="Release"></a>
</p>

<p align="center">
  <a href="https://github.com/sin99999/LocalCompanionMini/releases">ダウンロード（Releases）</a> ·
  <a href="https://github.com/sin99999/LocalCompanion">Windows 版 LocalCompanion</a> ·
  <a href="docs/Troubleshooting.md">トラブルシューティング</a> ·
  <a href="CONTRIBUTING.md">開発への参加</a>
</p>

## 使用技術一覧

<p>
  <img src="https://img.shields.io/badge/-Kotlin-7F52FF.svg?logo=kotlin&style=for-the-badge&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/-Jetpack_Compose-4285F4.svg?logo=jetpackcompose&style=for-the-badge&logoColor=white" alt="Jetpack Compose">
</p>

## LocalCompanionMini とは

このアプリは、Windows 向け [LocalCompanion](https://github.com/sin99999/LocalCompanion) の遠隔接続機能（スマートフォン連携）に接続する Android アプリです。自宅の PC の GPU とモデルと VOICEVOX を使って、スマートフォンから会話します。重いモデルを端末の中では動かさないので、電池の消費と発熱を抑えながら、PC と同じ品質の返答と音声を使えます。

現在の機能は次のとおりです。

- PC 版 LocalCompanion の設定画面でコピーした接続情報（JSON）を、「クリップボードから接続情報を貼り付け」で貼って接続できます。
- 接続先は、使う人のパソコンのアドレスとペアリング鍵です。アプリの中だけに保存します。APK には接続先も鍵も入っていません。
- PC に登録されているキャラクター一覧を取得し、スマホ側から切り替えて会話できます（PC 側の選択中キャラは書き換えません）。
- 返答は届いたところから表示され、途中で止められます。
- 入力欄の音声ボタンで、端末の音声認識を使ってメッセージを入れられます。
- 返答は文ができ次第、PC の VOICEVOX で読み上げを始めます。この読み上げは、設定の「PC の VOICEVOX で読み上げ」で切り替えます。オフのときや使えないときは、Android 標準の音声を予備で使えます。
- 設定で、パソコンに入っている VOICEVOX の話者を選べます。選ぶと、パソコンの話者も同じものに替わります。話者以外の設定は変わりません。この選択は、Windows 版 LocalCompanion 1.3.4 以降で使えます。
- 設定で、「会話からキャラクターを育てる」をオンまたはオフにできます。この切り替えは、パソコン側の同じ設定も書き換えます。オンのとき、この端末での会話のあと変更案が出ることがあります。案は、この端末の確認画面で承認したときだけ、パソコンのキャラクター設定へ保存されます。デフォルトの AI には使いません。この切り替えと確認には、この機能に対応した Windows 版 LocalCompanion が必要です。
- 設定の「PC のキャラクター」と「読み上げの話者」では、選んでいる名前を 1 行で表示します。欄を開くと、一覧から選べます。
- 会話の履歴はキャラクターごとに端末の中へ保存されます。新しい会話を始めたり、履歴を切り替えたり、消したりできます。
- チャットの文字サイズは、設定で 14 から 24 の範囲で変更できます。
- 写真を 1 枚付けて送れます。付けた写真は小さくした絵で見えます。送ったあとと、履歴から開き直したときも、その写真が見えます。写真は小さくしてパソコンの LocalCompanion へ渡し、読む処理はパソコン側で行います。パソコン側が写真を読めないときは、写真のボタンは使えません。画像入力に対応したモデルと mmproj が、パソコン側で必要です。
- 送信に失敗したときは、その文と写真を入力欄へ戻します。接続に失敗したときは、会話の画面からもう一度つなぎ直せます。

[トップへ](#top)

## 動作条件

- Android 8.0（API 26）以降を想定しています。開発時の確認端末は Pixel 8 Pro です（他機種は未確認です）。
- 接続先となる Windows 版 LocalCompanion で、スマートフォン連携をオンにしてください。はじめはオフです。
- 家の中の同じネットワークだけで使うときは、Windows 版の待ち受けを、そのネットワークのアドレスにしてください。この場合、Tailscale は不要です。スマートフォンも、その同じネットワークへ接続してください。
- 家の外からつなぐときは、パソコンとスマートフォンの両方に [Tailscale](https://tailscale.com/) をインストールし、同じアカウントでログインしてください。Windows 版の待ち受けは、`100.64` から始まる数字のアドレスにします。スマートフォン側でも Tailscale を接続したままにしてください。ホスト名では接続しません。Windows 版は、許可の画面ではいを押すと、そのアプリの TCP ポートだけを自宅のネットワークと Tailscale からの受信に通します。
- 接続先は、http でも https でも使えます。アドレスは、プライベートネットワークの IPv4 か、`100.64.0.0/10` だけです。`127.0.0.1` の接続情報は受け付けません。公開のインターネットアドレスへは鍵を送りません。

[トップへ](#top)

## インストール

公開している APK は、[Releases](https://github.com/sin99999/LocalCompanionMini/releases) にあります。スマートフォンのブラウザで、`LocalCompanionMini-0.3.10.apk` をダウンロードしてください。ダウンロードが終わったら、ブラウザのダウンロード一覧から、その APK を開いてください。ファイルはダウンロードフォルダにも保存されます。

初めて入れるときは、ブラウザからのインストールを許可する画面が出ます。許可したあと、もう一度その APK を開いてください。

次のバージョンも、同じ Releases から新しい APK をダウンロードして開くと、上書きして入れられます。

この APK には、接続先もペアリング鍵も入っていません。接続先は、Windows 版 LocalCompanion で「表示」を押してから渡します。このアプリでは、「クリップボードから接続情報を貼り付け」か「QRを読み取る」を使います。

[トップへ](#top)

## ソースから APK を作る

Android SDK と JDK 17 がある PC で、次を実行します（NDK や CMake は不要です）。

```text
gradlew.bat assembleDebug
```

成果物は `app/build/outputs/apk/debug/app-debug.apk` です。ビルドが成功しても、実機で正常に動く確認にはなりません。`assembleDebug` で作った APK と、Releases の APK は署名が違います。入れ替える際は、一度アンインストールが必要です。アンインストールすると、端末内の接続情報も消えます。

PC では `scripts/ship-debug.ps1` が公開前チェック、JVM の単体テスト、debug APK の作成を行います。Windows のエクスプローラー（PC）に、ダウンロードフォルダのある端末が 1 台だけ接続されているときは、名前を指定しなくても、その端末へ時刻付きのファイル名でコピーします。見えないときと、2 台以上のときはコピーしません。`-SkipCopy` を付けるとコピーしません。`-PhoneName` か環境変数 `ANDROID_MTP_PHONE_NAME` を指定したときは、その名前の端末へコピーします。

[トップへ](#top)

## ライセンス

MIT License です。詳細は [LICENSE](LICENSE) と [THIRD-PARTY.md](THIRD-PARTY.md) をご覧ください。
