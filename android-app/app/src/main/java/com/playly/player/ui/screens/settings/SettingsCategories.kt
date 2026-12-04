package com.playly.player.ui.screens.settings

import com.playly.player.core.i18n.AppLocale
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.playly.player.BuildConfig
import com.playly.player.R
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.components.RowDivider
import com.playly.player.designsystem.components.SettingsGroup

/** One section of the settings, opened on its own page from the list. */
enum class SettingsPage(@StringRes val title: Int, @DrawableRes val icon: Int, @StringRes val summary: Int) {
    Library(R.string.settings_section_library, R.drawable.ic_folder, R.string.settings_summary_library),
    Playback(R.string.settings_section_playback, R.drawable.ic_play, R.string.settings_summary_playback),
    Sound(R.string.settings_section_sound, R.drawable.ic_equalizer, R.string.settings_summary_sound),
    Appearance(R.string.settings_section_appearance, R.drawable.ic_image, R.string.settings_summary_appearance),
    Background(R.string.settings_section_background, R.drawable.ic_battery, R.string.settings_summary_background),
    Data(R.string.settings_section_data, R.drawable.ic_save, R.string.settings_summary_data),
    About(R.string.settings_section_about, R.drawable.ic_info, R.string.settings_summary_about),
}

/** The first settings page: a short list of sections, so nothing is buried in one long scroll. */
@Composable
internal fun SettingsCategories(state: SettingsUiState, errorCount: Int, onOpenLanguage: () -> Unit, onOpen: (SettingsPage) -> Unit) {
    Column {
        Spacer(Modifier.height(PlaylyTheme.spacing.xs))
        val groups = listOf(
            listOf(SettingsPage.Library, SettingsPage.Playback, SettingsPage.Sound),
            listOf(SettingsPage.Appearance, SettingsPage.Background, SettingsPage.Data),
            listOf(SettingsPage.About),
        )
        groups.forEachIndexed { groupIndex, group ->
            SettingsGroup {
                // Language opens its own screen (with search), next to About.
                if (groupIndex == groups.lastIndex) {
                    CategoryRow(R.drawable.ic_language, stringResource(R.string.settings_language), languageSummary(), onOpenLanguage)
                    RowDivider()
                }
                group.forEachIndexed { i, page ->
                    if (i > 0) RowDivider()
                    val summary = when (page) {
                        SettingsPage.Library -> when (state.sources.size) {
                            0 -> stringResource(R.string.settings_summary_library)
                            1 -> stringResource(R.string.settings_summary_library_folder, state.sources.first().source.displayName)
                            else -> stringResource(R.string.settings_summary_library_folders, state.sources.size)
                        }
                        SettingsPage.About -> if (errorCount > 0) {
                            stringResource(R.string.settings_summary_about_errors, BuildConfig.VERSION_NAME, errorCount)
                        } else {
                            stringResource(R.string.settings_summary_about, BuildConfig.VERSION_NAME)
                        }
                        else -> stringResource(page.summary)
                    }
                    CategoryRow(page.icon, stringResource(page.title), summary) { onOpen(page) }
                }
            }
            Spacer(Modifier.height(PlaylyTheme.spacing.md))
        }
    }
}

/** The chosen language in itself, or "System default · Deutsch". */
@Composable
private fun languageSummary(): String {
    val context = LocalContext.current
    val chosen = remember { AppLocale.chosen(context) }
    return chosen?.nativeName ?: (stringResource(R.string.language_system) + " · " + remember { AppLocale.systemLanguage() }.nativeName)
}

@Composable
private fun CategoryRow(@DrawableRes icon: Int, title: String, summary: String, onClick: () -> Unit) {
    val colors = PlaylyTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = PlaylyTheme.spacing.md, vertical = PlaylyTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(PlaylyTheme.shapes.small).background(colors.element),
            contentAlignment = Alignment.Center,
        ) { PlaylyIcon(icon, contentDescription = null, tint = colors.textPrimary, size = 20.dp) }
        Column(Modifier.weight(1f).padding(horizontal = PlaylyTheme.spacing.sm)) {
            Text(title, style = PlaylyTheme.typography.title, color = colors.textPrimary)
            Text(summary, style = PlaylyTheme.typography.subtitle, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PlaylyIcon(R.drawable.ic_chevron_right, contentDescription = null, tint = colors.textFaint, size = 20.dp)
    }
}
