package com.jiro.visualbrowser

import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.jiro.visualbrowser.data.BrowserDbHelper
import com.jiro.visualbrowser.core.state.BrowserStateManager
import com.jiro.visualbrowser.core.ui.MainScreen
import com.jiro.visualbrowser.ui.settings.SettingsScreen
import com.jiro.visualbrowser.plugin.gallery.ImageGalleryScreen

@Composable
fun MainNavigation(stateManager: BrowserStateManager, isInPipMode: Boolean) {
  val backStack = rememberNavBackStack(Main)

  NavDisplay(
    backStack = backStack,
    onBack = { backStack.removeLastOrNull() },
    entryProvider =
      entryProvider {
        entry<Main> {
          MainScreen(
            stateManager = stateManager,
            isInPipMode = isInPipMode,
            onItemClick = { navKey -> backStack.add(navKey) },
            modifier = Modifier.safeDrawingPadding()
          )
        }
        entry<Settings> {
          SettingsScreen(
            onBack = { backStack.removeLastOrNull() },
            onNavigateToCacheViewer = { /* CacheViewer removed */ },
            onNavigateToImageGallery = { backStack.add(ImageGallery) },
            modifier = Modifier.safeDrawingPadding()
          )
        }
        entry<ImageGallery> {
          ImageGalleryScreen(
            onBack = { backStack.removeLastOrNull() },
            modifier = Modifier.safeDrawingPadding()
          )
        }
      },
  )
}
