// SPDX-License-Identifier: AGPL-3.0-only
package com.kilokoi.fodafterface

import android.app.Activity
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/**
 * Wraps [MiuixTheme] and syncs the system-bar icon colour to the *actual* applied
 * surface brightness. Same approach as the original module: edge-to-edge (forced on
 * targetSdk 35+) means the system no longer tints the bar, and SystemBarStyle.auto
 * only follows the OS mode — deriving from the surface also covers in-app theming.
 */
@Composable
private fun MiuixAppTheme(content: @Composable () -> Unit) {
    val controller = remember { ThemeController(ColorSchemeMode.System) }
    MiuixTheme(controller = controller) {
        val surface = MiuixTheme.colorScheme.surface
        val isDark = 0.2126f * surface.red + 0.7152f * surface.green + 0.0722f * surface.blue < 0.5f
        val view = LocalView.current
        if (!view.isInEditMode) {
            SideEffect {
                val window = (view.context as? Activity)?.window ?: return@SideEffect
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = !isDark
                insetsController.isAppearanceLightNavigationBars = !isDark
            }
        }
        content()
    }
}

/**
 * Single-page settings screen built with miuix following HyperOS 4 design rules:
 * a large title, a single Card of standard preference rows (title + summary + control),
 * and a footnote. Using miuix token-based components keeps spacing, type scale and
 * press feedback consistent with the system look.
 */
class SettingsActivity : ComponentActivity() {

    private val prefs by lazy { getSharedPreferences(PREFS_GROUP, MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MiuixAppTheme {
                SettingsScreen(
                    initiallyEnabled = prefs.getBoolean(PREF_ENABLED, true),
                    initiallyIconHidden = isLauncherIconHidden(),
                    onEnabledChange = { prefs.edit().putBoolean(PREF_ENABLED, it).apply() },
                    onIconHiddenChange = { setLauncherIconHidden(it) },
                    onRestart = { restartSystemUi() },
                )
            }
        }
    }

    // The desktop icon is an activity-alias; disabling just the alias hides the icon
    // while the activity itself (and the LSPosed manager entry) stays available.
    private val launcherAlias by lazy {
        ComponentName(this, "$packageName.SettingsLauncher")
    }

    private fun isLauncherIconHidden(): Boolean =
        packageManager.getComponentEnabledSetting(launcherAlias) ==
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED

    private fun setLauncherIconHidden(hidden: Boolean) {
        packageManager.setComponentEnabledSetting(
            launcherAlias,
            if (hidden) PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            else PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

    private fun restartSystemUi() {
        MainScope().launch {
            val ok = withContext(Dispatchers.IO) { RootShell.restartSystemUi() }
            val msg = if (ok) R.string.restart_ok else R.string.restart_fail
            Toast.makeText(this@SettingsActivity, msg, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val PREFS_GROUP = "module"
        private const val PREF_ENABLED = "fod_after_face_enabled"
    }
}

@Composable
private fun SettingsScreen(
    initiallyEnabled: Boolean,
    initiallyIconHidden: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onIconHiddenChange: (Boolean) -> Unit,
    onRestart: () -> Unit,
) {
    var enabled by remember { mutableStateOf(initiallyEnabled) }
    var iconHidden by remember { mutableStateOf(initiallyIconHidden) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface)
            .verticalScroll(rememberScrollState()),
    ) {
        // Large page title — title1 token (32sp), matching HyperOS settings pages.
        // Single page, so no back arrow; keep a comfortable top inset below the status bar.
        Text(
            text = stringResource(R.string.page_title),
            modifier = Modifier.padding(start = 26.dp, top = 76.dp, end = 26.dp, bottom = 8.dp),
            style = MiuixTheme.textStyles.title1,
            color = MiuixTheme.colorScheme.onSurface,
        )

        Spacer(Modifier.height(16.dp))

        // Single Card (16dp radius) of standard preference rows.
        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            SwitchPreference(
                title = stringResource(R.string.settings_title),
                summary = stringResource(R.string.settings_desc),
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    onEnabledChange(it)
                },
            )

            // Inset separator between rows (preference rows don't draw one themselves).
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp)
                    .height(0.5.dp)
                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
            )

            SwitchPreference(
                title = stringResource(R.string.hide_icon_title),
                summary = stringResource(R.string.hide_icon_desc),
                checked = iconHidden,
                onCheckedChange = {
                    iconHidden = it
                    onIconHiddenChange(it)
                },
            )

            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp)
                    .height(0.5.dp)
                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
            )

            ArrowPreference(
                title = stringResource(R.string.restart_title),
                summary = stringResource(R.string.restart_desc),
                onClick = onRestart,
            )
        }

        // Footnote — footnote1 token (13sp).
        Text(
            text = stringResource(R.string.settings_note),
            modifier = Modifier.padding(horizontal = 26.dp, vertical = 14.dp),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}
