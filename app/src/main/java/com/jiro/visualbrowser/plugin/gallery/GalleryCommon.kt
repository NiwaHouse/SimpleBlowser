package com.jiro.visualbrowser.plugin.gallery

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/**
 * GalleryMode
 *
 * 目的: 画像ギャラリー（ライブラリ）の表示モード（タスク一覧、特定タスク詳細グリッド、フルスクリーン詳細表示）を定義します。
 */
enum class GalleryMode {
    /**
     * TaskList
     * 目的: これまでに実行された自動巡回タスクの履歴リストを表示するモードです。
     */
    TaskList,

    /**
     * TaskDetail
     * 目的: 選択されたタスクで保存された画像の一覧を表示するモードです。
     */
    TaskDetail,

    /**
     * FullScreen
     * 目的: 選択された画像を全画面で表示し、ズームやスライドショーを操作するモードです。
     */
    FullScreen
}

/**
 * formatBytes
 *
 * 目的: バイトサイズ数値を受け取り、可読性の高い単位付き文字列（B, KB, MB, GBなど）に変換します。
 *
 * @param bytes バイトサイズ数値
 * @return 単位付きサイズ文字列（例: 24.5 KB）
 */
fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val exp = (Math.log(bytes.toDouble()) / Math.log(1024.0)).toInt()
    val pre = "KMGTPE"[exp - 1]
    return String.format("%.1f %sB", bytes / Math.pow(1024.0, exp.toDouble()), pre)
}

/**
 * loadThumbnail
 *
 * 目的: 指定されたファイルパスの画像から、指定の解像度（大サムネイル/小サムネイル）に適した縮小ビットマップ（サムネイル）を生成してメモリ負荷を軽減します。
 *
 * @param filePath 画像ファイルの絶対パス
 * @param isLarge true の場合 240px、false の場合 100px をターゲットに縮小します
 * @return 生成された縮小 Bitmap オブジェクト（失敗時は null）
 */
fun loadThumbnail(filePath: String, isLarge: Boolean): Bitmap? {
    val file = File(filePath)
    if (!file.exists()) return null
    return try {
        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(filePath, options)
        
        val targetSize = if (isLarge) 240 else 100
        var inSampleSize = 1
        val halfHeight = options.outHeight / 2
        val halfWidth = options.outWidth / 2
        while (halfHeight / inSampleSize >= targetSize && halfWidth / inSampleSize >= targetSize) {
            inSampleSize *= 2
        }
        
        val loadOptions = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
        }
        BitmapFactory.decodeFile(filePath, loadOptions)
    } catch (e: Exception) {
        null
    }
}
