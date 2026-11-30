# ArcFlick

親指の可動域に合わせてキー配列が緩やかな**扇形（カーブ状）**に並ぶ、Android 向け片手操作・完全オフライン日本語フリックキーボード（IME）です。

## 主な機能
- **扇形 5 列フリックキーボード**: 全段均一な角丸ボタンサイズを保ちつつ、傾き角度・キー幅/高さ・間隔・余白・フリック判定距離・右手/左手モードをリアルタイム調整可能（フラット片手・フラット全幅・横画面自動切替・親指キャリブレーションにも対応）。
- **片手操作ジェスチャー＆打鍵フィードバック**:
  - スペースキーなぞりカーソル移動、`⌫` 左スワイプ一括削除（右戻しキャンセル）、トグル入力 ON/OFF（デフォルトはフリック専用）
  - バイブ強度 4 段階（オフ / 弱め / 標準 / 強め）・フリック切替振動・システム音量連動キー操作音＆音量倍率調整
- **Mozc（Google 日本語入力 OSS）ネイティブ変換 ＆ 実用機能**:
  - `libmozc.so` + `mozc.data`（約143万語辞書）を完全オフラインで内蔵。`INTERNET` 権限なし。
  - 任意位置の部分変換、オフラインユーザー辞書、インライン日付・時刻・簡易四則演算（`1200*1.1=`）、変換候補の長押しアクション（個別学習削除・辞書登録・定型文保存）、ワンタップ手動シークレットモード。
- **変換候補の柔軟な表示**: 上部折り返し縦スクロール（1段 / 2段、`⌄` で上端位置を動かさず下方向へシームレス展開）・キーボード背面に透けて全文読める横並び表示。
- **外観・背景画像・フォントカスタマイズ**:
  - **12 種のテーマ**: 端末追従 / ダーク / AMOLED 黒 / ライト / Catppuccin Mocha・Latte / Tokyo Night / GitHub Dark・Light / Nord / Dracula / Gruvbox Dark
  - **カスタム背景画像（権限不要 Photo Picker）**: 端末内の画像を壁紙に設定し、暗さ・ぼかし・キー不透明度（20%〜100%）を組み合わせて調整可能
  - **文字サイズ（70%〜140%）＆日本語フォントファミリー**: `M PLUS Rounded 1c` / `BIZ UDPGothic` / `Zen Kaku Gothic New` / `Shippori Mincho` / `DotGothic16` をオフライン同梱。端末内の `.ttf / .otf` カスタムフォント読み込みにも対応。
- **入力補助パネル**:
  - 英語 QWERTY ＋ 2ページ記号キーボード（`🌐` で 12キー ↔ QWERTY ワンタップ切替）
  - テキスト編集パネル（`↔`：十字カーソル・範囲選択トグル・行頭/行末・Undo/Redo・全選択・コピー/貼付）
  - カテゴリ別 記号キーボード / 絵文字キーボード
  - FLKB 風カレンダー日付入力（今日・明日・5種類の書式切替）
  - オフライン クリップボード履歴 ＆ 定型文（スニペット）タブパネル
- **Android OS 設定スタイルの階層型設定画面**: カテゴリ別の見やすい Material You UI と、各画面でのリアルタイム試し打ちに対応。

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
- 同梱フォント（M PLUS Rounded 1c / BIZ UDPGothic / Zen Kaku Gothic New / Shippori Mincho / DotGothic16）は SIL Open Font License 1.1 に基づき利用しています。
