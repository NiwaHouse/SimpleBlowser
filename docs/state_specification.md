# 状態仕様書 (State Specification)

## 1. 状態の全体像
本システムにおけるグローバルな状態は、ブラウザ基本動作を制御する「コア状態」と、拡張機能で利用する「プラグイン状態」に明確に分離されます。

```
[Global Scope]
  ├── Core State (コア共通)
  │     ├── tabs (タブリスト情報)
  │     └── activeTabId (現在選択中のアクティブタブ)
  │
  └── Plugin State (個別プラグイン管理)
        ├── crawlerState (クローラーの進捗、実行・停止フラグ)
        └── lastAnalysisResult (直近のページ解析結果キャッシュ)
```

---

## 2. コア状態 (Core State)

### 2.1. tabs (タブリスト)
- **型**: `List<BrowserTab>`
- **責務**: 開かれているすべてのブラウザタブの状態を保持する。
- **状態遷移ルール**:
  - `openTab(url)` 実行時: 新しい `BrowserTab` インスタンスが末尾に追加される。
  - `closeTab(tab)` 実行時: 対象インスタンスがリストから除外される。

### 2.2. activeTabId (アクティブタブID)
- **型**: `String?`
- **責務**: 現在ユーザーに表示している、または操作対象となっているアクティブなタブIDを識別する。
- **状態遷移ルール**:
  - タブの選択切り替え時に、切り替え先タブIDが代入される。
  - アクティブなタブが閉じられた場合、隣接するタブID、またはタブが全て閉じられた場合は `null` に遷移する。

---

## 3. プラグイン状態 (Plugin State)

### 3.1. crawlerState (クローラー状態)
- **保持するプロパティ**:
  - `crawlerRunning`: 自動巡回が稼働中か否かを示すブーリアン。
  - `crawlerDownloadedCount`: ダウンロードに成功した画像ファイル総数。
  - `currentTask`: 現在処理中の巡回タスク情報。
- **状態遷移ルール**:
  - `startParameterizedCrawler()` 実行時: `crawlerRunning` が `true` に遷移し、カウンタが初期化される。
  - `stopParameterizedCrawler()` 実行時: `crawlerRunning` が `false` に遷移し、バックグラウンド処理が一時中断する。

### 3.2. lastAnalysisResult (解析結果キャッシュ)
- **型**: `PageAnalysisResult?`
- **責務**: 直近で解析されたページの画像・リンク情報などをキャッシュし、ギャラリー表示等に引き渡す。
- **状態遷移ルール**:
  - `executePageAnalysisJs()` が成功した際に、パースされたデータが書き込まれる。
  - タブが切り替わる、または新規ページ読み込みが開始された場合、自動的に `null` にクリアされる。
