# 実装マトリックス (Implementation Matrix)

本プロジェクトの主要なファイル、役割、および依存関係のマトリックスです。

| ファイルパス | 役割 | 依存関係 |
| --- | --- | --- |
| [PageAnalyzer.kt](file:///home/jiro/Desktop/srcs/kotlin_simple_browserV2/app/src/main/java/com/jiro/visualbrowser/state/PageAnalyzer.kt) | WebページのHTML解析および画像等のリソース抽出処理を行う。 | `BrowserStateManager`, `kotlinx.coroutines` |
| [FullScreenImageViewer.kt](file:///home/jiro/Desktop/srcs/kotlin_simple_browserV2/app/src/main/java/com/jiro/visualbrowser/ui/gallery/FullScreenImageViewer.kt) | 画像を全画面表示し、ピンチズーム等の操作を提供するComposable。 | `androidx.compose` |
| [ImageGalleryScreen.kt](file:///home/jiro/Desktop/srcs/kotlin_simple_browserV2/app/src/main/java/com/jiro/visualbrowser/ui/gallery/ImageGalleryScreen.kt) | クローラーで取得した画像を一覧表示し、スライドショー再生や設定を行うUI画面。 | `BrowserDbHelper`, `androidx.compose` |
| [MainScreen.kt](file:///home/jiro/Desktop/srcs/kotlin_simple_browserV2/app/src/main/java/com/jiro/visualbrowser/ui/main/MainScreen.kt) | アプリケーションのメイン画面UI。WebViewの描画や各シートの制御を行う。 | `BrowserStateManager`, `TopBrowserBar`, `androidx.compose` |
| [TopBrowserBar.kt](file:///home/jiro/Desktop/srcs/kotlin_simple_browserV2/app/src/main/java/com/jiro/visualbrowser/ui/main/TopBrowserBar.kt) | 画面上部のアドレスバー、タブ一覧、ダウンロード進捗アイコン等を含むUI部品。 | `BrowserStateManager`, `androidx.compose` |
