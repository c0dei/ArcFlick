# ArcFlick

親指の可動域に合わせてキー配列が緩やかな**扇形（カーブ状）**に並ぶ、Android 向け片手操作・完全オフライン日本語フリックキーボード（IME）です。

## 主な機能
- **扇形 5 列フリックキーボード**: 全段均一な角丸ボタンサイズを保ちつつ、傾き角度・キー幅/高さ・間隔・余白・フリック判定距離・右手/左手モードをリアルタイム調整可能（フラット全幅モードにも対応）。
- **親指の軸に沿ったフリック判定**: 各キーの傾きに合わせてフリック方向を回転補正（画面軸への切替も可能）。
- **Mozc（Google 日本語入力 OSS）ネイティブ変換**: `libmozc.so` + `mozc.data`（約143万語辞書）を完全オフラインで内蔵。`INTERNET` 権限なし。
- **任意位置の部分変換**: 未確定入力中に `←` / `→` で区切り位置とカーソルを動かし、単語単位で部分確定・途中編集が可能。
- **変換候補の柔軟な表示**: 上部折り返し縦スクロール（1段 / 2段）・横空きスペース縦並び・3列展開グリッド。
- **入力・変換の学習機能**: ローカル学習＋Mozc 履歴学習の ON/OFF・リセット対応。
- **入力補助パネル**:
  - 英語 QWERTY ＋ 2ページ記号キーボード（`🌐` で 12キー ↔ QWERTY ワンタップ切替）
  - カテゴリ別 記号キーボード / 絵文字キーボード
  - FLKB 風カレンダー日付入力（今日・明日・5種類の書式切替）
  - オフライン クリップボード履歴（ピン留め・個別削除・履歴消去）
- **12 種のテーマ**: 端末追従 / ダーク / AMOLED 黒 / ライト / Catppuccin Mocha・Latte / Tokyo Night / GitHub Dark・Light / Nord / Dracula / Gruvbox Dark。

## ビルド方法

### 1. Mozc ネイティブライブラリ＆辞書の生成（Docker）
`libmozc.so`（`arm64-v8a`・16KB ページサイズ対応）と `mozc.data` はリポジトリに含めていません。`mozc-builder/` の Docker イメージから再現ビルドできます：

```bash
docker build -t arcflick-mozc-builder ./mozc-builder
mkdir -p ./mozc-builder/out
docker run --rm -v "$(pwd)/mozc-builder/out:/out" arcflick-mozc-builder
```

生成された成果物を以下に配置します：
- `mozc-builder/out/libmozc.so` → `app/src/main/jniLibs/arm64-v8a/libmozc.so`
- `mozc-builder/out/mozc.data` → `app/src/main/assets/mozc.data`

*(※配置しない場合でもビルド・起動可能で、自動的にひらがな/カタカナのフォールバックエンジンで動作します)*

### 2. Android アプリのビルド（JDK 17 / Android SDK 36）
```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## ライセンス・謝辞
- かな漢字変換エンジンとして [Google Mozc](https://github.com/google/mozc)（BSD-3-Clause License）を利用しています。
