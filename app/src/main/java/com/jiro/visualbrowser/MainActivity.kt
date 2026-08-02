package com.jiro.visualbrowser

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.jiro.visualbrowser.data.BrowserDbHelper
import com.jiro.visualbrowser.core.state.BrowserStateManager
import com.jiro.visualbrowser.theme.KotlinSimpleBrowserTheme

class MainActivity : ComponentActivity() {
  
  lateinit var dbHelper: BrowserDbHelper
  lateinit var stateManager: BrowserStateManager
  var isInPipMode by mutableStateOf(false)

  override fun onCreate(savedInstanceState: Bundle?) {
    android.webkit.WebView.enableSlowWholeDocumentDraw()
    super.onCreate(savedInstanceState)

    dbHelper = BrowserDbHelper(this)
    stateManager = BrowserStateManager(this, dbHelper)

    enableEdgeToEdge()
    setContent {
      KotlinSimpleBrowserTheme { 
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { 
          MainNavigation(stateManager, isInPipMode) 
        } 
      }
    }
  }

  override fun onUserLeaveHint() {
    super.onUserLeaveHint()
    if (::stateManager.isInitialized && stateManager.isCrawlerRunning) {
      enterPip()
    }
  }

  fun enterPip() {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
      val params = android.app.PictureInPictureParams.Builder()
        .setAspectRatio(android.util.Rational(1, 1))
        .build()
      enterPictureInPictureMode(params)
    }
  }

  override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
    super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
    isInPipMode = isInPictureInPictureMode
  }

  override fun onDestroy() {
    if (::stateManager.isInitialized) {
      stateManager.destroy()
    }
    super.onDestroy()
  }
}
