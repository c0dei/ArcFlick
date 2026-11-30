# ArcFlick 開発・運用引き継ぎドキュメント（HANDOFF）

最終更新日: 2026-11-30  
最新リリース: **v1.1.0**（https://github.com/c0dei/ArcFlick/releases/tag/v1.1.0）  
GitHub リポジトリ: https://github.com/c0dei/ArcFlick

このドキュメントは、チャットセッションをクリアした後でも次回すぐに開発・ビルド・リリース作業を再開できるよう、ArcFlick の全体像・環境・設計上の制約・ハマりどころをまとめたものです。

---

## 1. プロジェクト概要と絶対ルール

- **アプリ名 / パッケージ名**: ArcFlick / `com.arcflick.ime`
- **コンセプト**: iOS の **FLKB**（親指の可動域に沿う緩やかな扇形レイアウト・全段均一の角丸キー）と **Samsung Keyboard**（モード切替・QWERTY＋2ページ記号配列・各種補助パネル）の良いところを組み合わせた、Android 向け片手操作・完全オフライン日本語フリック IME。
- **絶対ルール（プライバシー・権限）**:
  - **完全オフライン設計**: `AndroidManifest.xml` に `INTERNET` 権限やネットワーク系権限を**絶対に追加しない**。
  - **クラウド自動バックアップ無効**: `android:allowBackup="false"` を維持する（学習履歴・クリップボード履歴がクラウドへ送信されないようにするため）。
  - **不要権限ゼロ**: カスタムフォント・背景画像読み込みも Android 標準の SAF / Photo Picker を使用し、ストレージ権限は要求しない（バイブ強度調整用の通常権限 `VIBRATE` のみ使用）。

---

## 2. 開発・ビルド・実機テスト環境

- **ワークスペース**: `e:\Antigravity\ArcFlick`（Windows / PowerShell 5.1）
  - ※PowerShell 5.1 は `&&` が使えないため、コマンド連結は `; if ($LASTEXITCODE -eq 0) { ... }` を使用する。
- **JDK 17**: `C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot`
  - Gradle 実行前に `$env:JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"` を設定する。
- **Android SDK**: `C:\Users\kodai\AppData\Local\Android\Sdk`（`compileSdk = 36` / `targetSdk = 36` / `minSdk = 26`）
- **実機テスト端末**: Samsung Galaxy `SM-S942C`（Android 17 / API 37, `1080x2340`, 420 dpi）
  - Wi-Fi adb 接続先: `192.168.11.4:5555`
  - **注意**: 現在スマホには **リリース署名版（`v1.1.0`）** がインストールされている。デバッグ署名版（`assembleDebug`）を上書きすると署名不一致エラーになるため、テスト時はリリースビルド（`assembleRelease`）で上書きするか、デバッグ版を入れる場合は一度 `adb uninstall com.arcflick.ime` が必要。
- **GitHub 認証**:
  - `gh` CLI が `c0dei` アカウントでログイン済み。
  - Windows 環境で `git push` が Git Credential Manager の認証待ちで止まる場合は、以下で確実にプッシュできる：
    ```powershell
    git -c credential.helper= -c 'credential.helper=!gh auth git-credential' push origin main
    ```

### 署名鍵（Git 管理外）
- `arcflick-release.jks` / `keystore.properties` は `.gitignore` で除外済み（Google ドライブにもバックアップ済み）。
- 証明書の識別名は `CN=ArcFlick, O=c0dei, C=JP`（本名・住所なし）。
- `keystore.properties` が存在しない環境でも `./gradlew assembleRelease` は debug 署名へフォールバックしてビルド可能。

---

## 3. Mozc ネイティブ変換エンジン（Docker 再現ビルド）

- **ローカル配置先（`.gitignore` 対象）**:
  - `app/src/main/jniLibs/arm64-v8a/libmozc.so`（約 15 MB、16KB ページサイズ対応）
  - `app/src/main/assets/mozc.data`（約 18 MB、約 143 万語辞書、`app/build.gradle.kts` で `noCompress += "data"` 指定済み）
- **再ビルド方法**（Docker が必要）:
  ```bash
  docker build -t arcflick-mozc-builder ./mozc-builder
  mkdir -p ./mozc-builder/out
  docker run --rm -v "$(pwd)/mozc-builder/out:/out" arcflick-mozc-builder
  ```
  - 成果物 `mozc-builder/out/libmozc.so` と `mozc.data` を上記パスへコピーする。
  - 内部的に `//android/jni:mozc.arm64 --config oss_android --config release_build` と `//data_manager/oss:mozc.data --config oss_linux --config release_build` の 2 段階ビルドになっている。
- **JNI 重要ルール**:
  - `app/src/main/kotlin/com/google/android/apps/inputmethod/libs/mozc/session/MozcJni.kt` のパッケージ名・クラス名・メソッド名は `libmozc.so` 側の `mozcjni.cc` と完全一致しているため変更禁止。
  - `app/proguard-rules.pro` に `-keep class com.google.android.apps.inputmethod.libs.mozc.session.MozcJni { *; }` が必須（R8 有効時のクラッシュ防止）。

---

## 4. アーキテクチャ・主要ファイル一覧

### 設定画面（Jetpack Compose / Material You）
- `app/src/main/kotlin/com/arcflick/ime/MainActivity.kt` / `ThumbCalibrationDialog.kt`
  - Android OS 設定アプリ風の階層型 UI（`LargeTopAppBar` + 丸角グループ + 5 カテゴリ別サブページ + 各ページ上部のリアルタイム試し打ち欄）。
  - 画面最下部の実キーボード位置に合わせる親指キャリブレーションウィザード、ユーザー辞書＆定型文管理 UI、背景画像（Photo Picker＋暗さ/ぼかし）、横画面レイアウト切替、打鍵フィードバック（バイブ4段階・キー音音量）を含む。
  - カテゴリ: **テーマと外観** / **レイアウトとサイズ** / **変換候補と表示** / **フリックと入力操作** / **学習・プライバシー・情報**。

### 設定・モデル・テーマ・フォント
- `app/src/main/kotlin/com/arcflick/ime/model/ArcConfig.kt`
  - `SharedPreferences`（`arcflick_prefs_v3`）で永続化。IME 側は `OnSharedPreferenceChangeListener` でリアルタイム反映。
  - `ArcPreset`（標準 / コンパクト / 大きめ / フラット片手 / フラット全幅）、`CandidatePosition`（TOP / SIDE / BOTH）、`FlickPreviewStyle`（SIMPLE / FIVE_WAY_ROUND / FIVE_WAY_SQUARE）、`HapticStrength`（OFF / LIGHT / MEDIUM / STRONG）、`LandscapeLayoutMode`（FOLLOW_PORTRAIT / FLAT_FULL / QWERTY）。
  - `KeyboardFontFamily` + `KeyboardFontResolver`：5 種の SIL OFL 日本語フォント同梱（`app/src/main/assets/fonts/`）＋カスタム `.ttf/.otf` インポート（`filesDir/custom_font.ttf`）。
- `app/src/main/kotlin/com/arcflick/ime/model/KeyboardBackgroundResolver.kt`
  - Photo Picker（権限不要）＋ `ImageDecoder`（`ALLOCATOR_SOFTWARE`・HEIC/EXIF 回転対応）で背景画像を `filesDir/custom_bg.jpg` へ保存。
- `app/src/main/kotlin/com/arcflick/ime/model/UserDictionaryStore.kt`
  - オフラインのユーザー辞書（よみ→単語）＆定型文（スニペット）ストア。
- `app/src/main/kotlin/com/arcflick/ime/model/KeyboardTheme.kt`
  - 12 テーマ（SYSTEM / DARK / AMOLED / LIGHT / Catppuccin Mocha・Latte / Tokyo Night / GitHub Dark・Light / Nord / Dracula / Gruvbox Dark）。
- `app/src/main/kotlin/com/arcflick/ime/model/FlickKey.kt`
  - かな 12 キー / 英字 12 キー（小文字のみ、`a/A` で大文字小文字切替）/ 数字 12 キー（Samsung 準拠サブラベル）の定義。
- `app/src/main/kotlin/com/arcflick/ime/model/ClipboardHistoryManager.kt`
  - 最大 25 件のオフライン クリップボード履歴（ピン留め・個別削除・未ピン一括消去・シークレットモード時の記録停止対応）。

### IME サービス & ビュー（`app/src/main/kotlin/com/arcflick/ime/ime/`）
- `ArcFlickImeService.kt` — IME 本体。部分変換（`←`/`→`）、カーソル位置同期、手動シークレットモード、インライン日付・時刻・計算変換、背景画像・横画面レイアウト自動切替、各パネルの開閉制御。
- `KeyboardFeedbackHelper.kt` — `VibratorManager`（強度4段階）＆ `AudioManager`（`STREAM_SYSTEM` 音量連動＋アプリ内倍率）による打鍵フィードバック。
- `ArcKeyboardView.kt` — 扇形 4×5 フリックキーボード。フラット全幅対応、極座標フリック判定、スペースキーなぞりカーソル移動、`⌫` 左スワイプ一括削除（右戻しキャンセル）、トグル入力 ON/OFF、白モノクローム地球アイコン、キー不透明度（20%〜100%）。
- `QwertyKeyboardView.kt` — Samsung 準拠 5 段 QWERTY ＋ `1/2`・`2/2` 記号ページ、スペースキーなぞりカーソル移動、`⌫` 左スワイプ一括削除、キー不透明度・背景透過・フォント対応。
- `FlickPreviewOverlayView.kt` — 非タッチ `PopupWindow` によるフリックプレビュー（全段でキー上端からの距離を完全統一）。シンプル・丸型（個別枠線なし）・四角型、キーボード傾き連動回転 ON/OFF 対応。
- `CandidateBarView.kt` — 上部候補バー。固定チップ高による画面幅折り返し＋縦スクロール（1段/2段、次行見切れ＆顔文字高さブレなし）。`⌄` で上端を動かさずそのまま下方向（キーボード領域）へ展開。ツールバー（`📅 / ☺ / !? / 📋 / ↔ / ⇄ / ⚙`）＋左ステータス欄タップで手動シークレットモード切替。
- `SideCandidateListView.kt` — `ArcKeyboardView` の**背面**に配置される縦並び候補リスト（画面幅約 62%）。長押しアクション対応。
- `CandidateActionOverlayView.kt` — 候補長押しメニュー（学習履歴から個別削除・ユーザー辞書登録・定型文保存）。
- `TextEditPanelView.kt` — 十字カーソル（長押し連続移動）・範囲選択トグル・行頭/行末・元に戻す/やり直す・全選択・コピー・切り取り・貼り付け・選択解除・`⌫`。
- `CalendarPanelView.kt` — FLKB 風カレンダー日付入力（`<` / `>` / `⌫`、相対日数表示、`あいう` / `今日` / `明日` / `書式` で 5 書式切替）。
- `SymbolPanelView.kt` / `EmojiPanelView.kt` / `ClipboardPanelView.kt` — カテゴリ別記号・絵文字・クリップボード履歴＆定型文タブパネル（いずれもタップハイライト・ナビゲーションバー余白対応）。

### 変換エンジン（`app/src/main/kotlin/com/arcflick/ime/engine/`）
- `ConversionEngine.kt` — 共通インターフェース。
- `MozcConversionEngine.kt` / `MozcWireCodec.kt` — 依存ゼロの Protobuf ワイヤコーデックによる Mozc セッション制御（変換・学習 ON/OFF・個別学習削除・シークレットモード・履歴クリア）。
- `InlineConversionProvider.kt` — 完全オフラインの日付・時刻キーワード変換（「きょう」「いま」等）と末尾 `=` 簡易四則演算パーサー。
- `UserLearningStore.kt` — オフライン変換頻度学習ストア（個別削除・リセット対応）。

### アイコン・リソース
- `app/src/main/res/drawable/ic_launcher_background.xml` / `ic_launcher_foreground.xml`
- `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` / `ic_launcher_round.xml`（モノクロームテーマアイコン対応）
- `app/src/main/assets/fonts/` — `MPLUSRounded1c-Regular.ttf`, `BIZUDPGothic-Regular.ttf`, `ZenKakuGothicNew-Regular.ttf`, `ShipporiMincho-Regular.ttf`, `DotGothic16-Regular.ttf`

---

## 5. ユーザー要望・仕様上のこだわり＆過去のハマりどころ

### 仕様上のこだわり（勝手に変えないこと）
1. `ABC` / `あ` キーの長押しで QWERTY 切替は**行わない**（地球アイコン `🌐` のみで切替）。
2. 地球アイコン `🌐` は絵文字ではなく **Canvas で描く白モノクローム**にする（他キー文字色と統一）。
3. 12 キー英字フリックは**小文字のみ**（大文字は `a/A` キーで切替）。
4. QWERTY の `1/2`・`2/2` 記号配列は Samsung Keyboard 準拠、`改行` キー幅をページ間で変化させない。
5. 丸型フリックプレビューでは文字ごとの個別枠線は描かず、四角型と同じく外枠 1 枚＋選択中のみハイライトにする。

### 技術的なハマりどころ（再発防止）
1. **IME が画面上端に飛ぶ問題**: `InputMethodService` の `WRAP_CONTENT` な `FrameLayout` 内に `MATCH_PARENT` 高さのオーバーレイを入れない。`ArcFlickImeService.kt` の `syncKbOverlayHeight`（`post { ... }`）で実測高さへ同期する方式を維持する。
2. **最上段のフリックプレビューが押し下げられる問題**: キーボード内 View ではなく非タッチ `PopupWindow`（`isClippingEnabled = false`）で描画する。
3. **Compose `OutlinedTextField` での部分変換カーソルズレ**: `ic.beginBatchEdit()` 内だと `getExtractedText()` が反映前の古い位置を返すため、`setComposingText()` を先に行ってから `beginBatchEdit()` 外で `getExtractedText()` → `setSelection()` を呼ぶ。
4. **下部ナビゲーションバー被り**: すべての下部パネル（`ArcKeyboardView`, `QwertyKeyboardView`, `SideCandidateListView`, `CandidateGridOverlayView`, `CalendarPanelView`, `SymbolPanelView`, `EmojiPanelView`, `ClipboardPanelView`）に `WindowInsetsCompat.Type.navigationBars()` の `bottom` 余白を適用すること。

---

## 6. 次回バージョン（例: `v1.0.1`）のリリース手順

1. `app/build.gradle.kts` の `versionCode`（`1` → `2`）と `versionName`（`"1.0.0"` → `"1.0.1"`）を更新し、`MainActivity.kt` のバージョン表記も合わせる。
2. リリースビルドを実行：
   ```powershell
   $env:JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"
   .\gradlew.bat assembleRelease bundleRelease
   ```
3. 実機テスト（Wi-Fi adb でそのまま上書き可能）：
   ```powershell
   & "C:\Users\kodai\AppData\Local\Android\Sdk\platform-tools\adb.exe" -s 192.168.11.4:5555 install -r "e:\Antigravity\ArcFlick\app\build\outputs\apk\release\app-release.apk"
   ```
4. コミット＆プッシュ：
   ```powershell
   git add -A; git commit -m "Release v1.0.1"
   git -c credential.helper= -c 'credential.helper=!gh auth git-credential' push origin main
   ```
5. GitHub Releases へ公開：
   ```powershell
   Copy-Item "e:\Antigravity\ArcFlick\app\build\outputs\apk\release\app-release.apk" "e:\Antigravity\ArcFlick\app\build\outputs\apk\release\ArcFlick-v1.0.1.apk" -Force
   gh release create v1.0.1 "e:\Antigravity\ArcFlick\app\build\outputs\apk\release\ArcFlick-v1.0.1.apk" --title "ArcFlick v1.0.1" --generate-notes
   ```
6. Google Play ストアへ出す場合は `app/build/outputs/bundle/release/app-release.aab` とプライバシーポリシー URL（`https://github.com/c0dei/ArcFlick/blob/main/PRIVACY_POLICY.md`）を使用する。
