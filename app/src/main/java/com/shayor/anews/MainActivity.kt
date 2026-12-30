package com.shayor.anews

import android.app.UiModeManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.shayor.anews.data.Digest
import com.shayor.anews.ui.Page
import com.shayor.anews.ui.Shell
import com.shayor.anews.ui.kit.Colours
import com.shayor.anews.ui.kit.ThemeMode
import com.shayor.anews.ui.kit.Tone

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels()
    private val app get() = application as AnewsApp

    override fun onCreate(savedInstanceState: Bundle?) {
        Tone.colours = app.prefs.now.run { Colours.find(colours, own) }
        applyTheme(app.prefs.now.theme, resources.configuration)
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(null) // the app paints every pixel itself
        setContent { Shell(model) { applyTheme(it, resources.configuration) } }
        if (savedInstanceState == null) openFrom(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    override fun onStart() {
        super.onStart()
        app.alerts.visible = true
        model.returned()
    }

    override fun onStop() {
        app.alerts.visible = false
        super.onStop()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyTheme(app.prefs.now.theme, newConfig)
    }

    private fun applyTheme(theme: ThemeMode, config: Configuration) {
        Tone.dark = theme.isDark(config.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
        val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { Tone.dark }
        enableEdgeToEdge(bars, bars)
        // Told to the system too, so the launch screen has the right colour the next time.
        if (Build.VERSION.SDK_INT >= 31) getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (theme) {
                ThemeMode.Light -> UiModeManager.MODE_NIGHT_NO
                ThemeMode.Dark -> UiModeManager.MODE_NIGHT_YES
                ThemeMode.Auto -> UiModeManager.MODE_NIGHT_AUTO
            },
        )
    }

    /** Notifications and links to AniList lead to a page. */
    private fun openFrom(intent: Intent) {
        val address = intent.data ?: return
        intent.data = null
        val parts = address.pathSegments
        when {
            address.scheme == "anews" && address.host == "story" -> parts.firstOrNull()?.toLongOrNull()?.let(model::openStory)
            address.scheme == "anews" && address.host == "title" -> parts.firstOrNull()?.toIntOrNull()?.let(model::openTitle)
            address.scheme == "anews" && address.host == "chapter" -> parts.firstOrNull()?.toIntOrNull()?.let { model.openChapter(it) }
            address.scheme == "anews" && address.host == "today" -> model.navigator.open(Page.Today(Digest.read(address.getQueryParameter("episodes"), address.getQueryParameter("stories"))))
            address.scheme == "anews" && address.host == "explore" -> model.navigator.open(Page.Explore)
            address.host == "anilist.co" && parts.size >= 2 -> parts[1].toIntOrNull()?.let(model::openTitle)
        }
    }
}
