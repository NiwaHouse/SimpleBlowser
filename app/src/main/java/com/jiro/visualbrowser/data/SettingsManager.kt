package com.jiro.visualbrowser.data

import android.content.Context
import android.os.Environment
import java.io.File

class SettingsManager(private val context: Context) {
    private val prefs = context.getSharedPreferences("browser_settings", Context.MODE_PRIVATE)

    var downloadFolder: String
        get() = prefs.getString("download_folder", null) ?: getDefaultDownloadFolder()
        set(value) = prefs.edit().putString("download_folder", value).apply()

    var proxyCacheFolder: String
        get() = prefs.getString("proxy_cache_folder", null) ?: getDefaultCacheFolder()
        set(value) = prefs.edit().putString("proxy_cache_folder", value).apply()

    var isProxyMode: Boolean
        get() = prefs.getBoolean("is_proxy_mode", false)
        set(value) = prefs.edit().putBoolean("is_proxy_mode", value).apply()

    var isOfflineMode: Boolean
        get() = prefs.getBoolean("is_offline_mode", false)
        set(value) = prefs.edit().putBoolean("is_offline_mode", value).apply()

    var databaseFolder: String
        get() = prefs.getString("database_folder", null) ?: getDefaultDatabaseFolder()
        set(value) = prefs.edit().putString("database_folder", value).apply()

    var crawlerDepth: Int
        get() = prefs.getInt("crawler_depth", 1)
        set(value) = prefs.edit().putInt("crawler_depth", value).apply()

    var crawlerSameDomainOnly: Boolean
        get() = prefs.getBoolean("crawler_same_domain_only", true)
        set(value) = prefs.edit().putBoolean("crawler_same_domain_only", value).apply()

    var crawlerBelowPrefixOnly: Boolean
        get() = prefs.getBoolean("crawler_below_prefix_only", true)
        set(value) = prefs.edit().putBoolean("crawler_below_prefix_only", value).apply()

    var crawlerImageFolder: String
        get() = prefs.getString("crawler_image_folder", null) ?: getDefaultCrawlerImageFolder()
        set(value) = prefs.edit().putString("crawler_image_folder", value).apply()

    var recordVideoFolder: String
        get() = prefs.getString("record_video_folder", null) ?: getDefaultRecordVideoFolder()
        set(value) = prefs.edit().putString("record_video_folder", value).apply()

    fun getDefaultDownloadFolder(): String {
        return context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.absolutePath
            ?: (context.filesDir.absolutePath + "/downloads")
    }

    fun getDefaultCacheFolder(): String {
        return context.cacheDir.absolutePath + "/proxy_cache"
    }

    fun getDefaultDatabaseFolder(): String {
        return context.getDatabasePath("browser.db").parentFile?.absolutePath
            ?: (context.filesDir.absolutePath + "/databases")
    }

    fun getDefaultCrawlerImageFolder(): String {
        return context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)?.absolutePath
            ?: (context.filesDir.absolutePath + "/crawler_images")
    }

    fun getDefaultRecordVideoFolder(): String {
        return context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)?.absolutePath
            ?: (context.filesDir.absolutePath + "/video_captures")
    }

    var crawlerMinImageSizeKb: Int
        get() = prefs.getInt("crawler_min_image_size_kb", 1)
        set(value) = prefs.edit().putInt("crawler_min_image_size_kb", value).apply()

    var minCacheFileSizeKb: Int
        get() = prefs.getInt("min_cache_size_kb", 1)
        set(value) = prefs.edit().putInt("min_cache_size_kb", value).apply()

    var cacheExtensions: String
        get() = prefs.getString("cache_extensions", "mp4,ts,js,css,png,jpg") ?: "mp4,ts,js,css,png,jpg"
        set(value) = prefs.edit().putString("cache_extensions", value).apply()

    var openInNewTab: Boolean
        get() = prefs.getBoolean("open_in_new_tab", false)
        set(value) = prefs.edit().putBoolean("open_in_new_tab", value).apply()

    var sameDomainOnly: Boolean
        get() = prefs.getBoolean("same_domain_only", false)
        set(value) = prefs.edit().putBoolean("same_domain_only", value).apply()

    var isMinimumMode: Boolean
        get() = prefs.getBoolean("is_minimum_mode", false)
        set(value) = prefs.edit().putBoolean("is_minimum_mode", value).apply()

    var tabCloseActiveRule: String
        get() = prefs.getString("tab_close_active_rule", "LEFT") ?: "LEFT"
        set(value) = prefs.edit().putString("tab_close_active_rule", value).apply()
}

