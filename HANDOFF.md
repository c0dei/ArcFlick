# ArcFlick（仮称）プロジェクト引き継ぎメモ

## 1. プロジェクト概要
- **仮アプリ名**: ArcFlick（アークフリック）
- **対象OS**: Android（`minSdk = 26`, `compileSdk = 36`, `targetSdk = 36`）
- **パッケージ名**: `com.arcflick.ime`
- **コンセプト**:
  - 親指の可動域に合わせて、キー配列全体が**緩やかな扇形（カーブ状）**に表示される片手操作向け日本語フリックキーボードアプリ（IME）。
  - iPhone / iPad 向けアプリ「FLKB」のように、**全段で均一な角丸ボタンサイズを保ちつつ、大半径の緩やかな弧を描く**レイアウトを目指す。
  - **完全オフライン設計**: `INTERNET` 権限を使用しない。

---

## 2. 開発環境・検証端末（構築済み）
- **JDK**: Eclipse Temurin JDK 17 (`C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot`)
- **Android CLI**: `v1.1.16919734` (`C:\Users\kodai\AppData\AndroidCLI\android.exe`)
- **Android SDK**: `C:\Users\kodai\AppData\Local\Android\Sdk`
  - 導入済み: `platform-tools` (`adb v37.0.3`), `platforms/android-35`, `platforms/android-36`, `build-tools/35.0.0`, `build-tools/36.0.0`
- **ビルドコマンド例（PowerShell）**:
  ```powershell
  $env:JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"
  .\gradlew.bat assembleDebug
  ```
- **実機インストールコマンド例**:
  ```powershell
  C:\Users\kodai\AppData\Local\Android\Sdk\platform-tools\adb.exe install -r app\build\outputs\apk\debug\app-debug.apk
  ```
- **検証実機**:
  - モデル: `SM-S942C`（シリアル: `RFGL21NVGNB`）
  - OS: Android 17（API 37）
  - 画面: `1080 × 2340`（密度 420 dpi / 約 `411 × 891 dp`）
  - USB デバッグ承認済み（ワイヤレスデバッグも端末側 ON）

---

## 3. 現在の進捗（フェーズ1：プロトタイプ）
### 実装済みファイル
- `app/src/main/kotlin/com/arcflick/ime/model/ArcConfig.kt` — レイアウト・フリック設定モデル（`SharedPreferences` 名: `arcflick_prefs_v2`）
- `app/src/main/kotlin/com/arcflick/ime/model/FlickKey.kt` — 日本語 12 キー＋機能キー（`⌫`・`空白`・`改行`・`⇄`）および濁点・半濁点・小文字トグル定義
- `app/src/main/kotlin/com/arcflick/ime/ime/ArcKeyboardView.kt` — 全段均一サイズの角丸キーによる緩やかな扇形 `Canvas` 描画、回転矩形ヒットテスト、扇軸/画面軸フリック判定、5方向フリックプレビュー、`navigationBars` インセット対応、`⌫` 長押し連続削除
- `app/src/main/kotlin/com/arcflick/ime/ime/ArcFlickImeService.kt` — `InputMethodService` 本体（設定変更をリアルタイム反映）
- `app/src/main/kotlin/com/arcflick/ime/MainActivity.kt` — IME 有効化・切替ボタン、試し打ちエリア、リアルタイム調整スライダー

### 現在の実機チューニング値（2026-11-29 時点）
実機で調整した現在の設定値（`arcflick_prefs_v2.xml` より取得）：

| 項目 | 設定値 | 備考 |
| --- | --- | --- |
| モード (`is_right_handed`) | 右手モード (`true`) | |
| 扇軸フリック判定 (`align_flick_to_arc`) | ON (`true`) | |
| 扇形ガイド弧 (`show_thumb_guide`) | ON (`true`) | |
| 扇形の傾き / 1列あたり (`column_tilt_deg`) | **3.0°**（全体 9°） | 初期値 4.5° から調整 |
| キーの幅 (`key_width_dp`) | **66 dp** | |
| キーの高さ (`key_height_dp`) | **55 dp** | 初期値 52 dp から調整 |
| キー間隔 (`key_gap_dp`) | **8 dp** | 初期値 6 dp から調整 |
| 端からの横余白 (`horizontal_margin_dp`) | **12 dp** | 初期値 10 dp から調整 |
| 下端の余白 (`bottom_margin_dp`) | **16 dp** | 初期値 12 dp から調整 |
| フリック判定距離 (`flick_threshold_dp`) | **18 dp** | **※感度はまだ未確認** |

---

## 4. 次のアクション（次回再開時）
1. **フリック感度の実機検証**:
   - 現在の設定値（特に `flick_threshold_dp = 18 dp` と `align_flick_to_arc` の ON/OFF）で実際に文章を試し打ちし、誤爆・反応の遅さ・方向ズレなどを確認する。
2. **好みの設定値をデフォルト値としてコードへ反映**:
   - 感触が固まったら `ArcConfig.kt` の初期値を実機チューニング値に更新する。
3. **フェーズ1の追加ブラッシュアップ（必要に応じて）**:
   - 5列構成（FLKB のような左端ユーティリティ列：絵文字・英数切替・カーソル等）や、左空きスペースへのUI配置の検討。
   - キー表示の視認性・タップ/フリックのアニメーションやプレビュー位置の微調整。
4. **フェーズ2：日本語かな漢字変換の選定・組み込み**:
   - 候補：Mozc / SKK 方式 / ローカル辞書ベース変換
