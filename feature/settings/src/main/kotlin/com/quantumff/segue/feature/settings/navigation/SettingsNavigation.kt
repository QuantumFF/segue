package com.quantumff.segue.feature.settings.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.quantumff.segue.core.designsystem.component.ScreenBackground
import com.quantumff.segue.feature.settings.LicensesScreen
import com.quantumff.segue.feature.settings.SettingsScreen
import com.quantumff.segue.feature.settings.SettingsSection
import kotlinx.serialization.Serializable

/**
 * Settings, opened at the top or at [section], a [SettingsSection] name. [reviewServerId] opens
 * that server's Advanced editor.
 */
@Serializable
data class SettingsRoute(val section: String? = null, val reviewServerId: String? = null)

@Serializable
data object LicensesRoute

/** Opens Settings, at [section] when given, or in [reviewServerId]'s Advanced editor. */
fun NavController.navigateToSettings(
    section: SettingsSection? = null,
    navOptions: NavOptions? = null,
    reviewServerId: String? = null,
) = navigate(SettingsRoute(section?.name, reviewServerId), navOptions)

fun NavController.navigateToLicenses(navOptions: NavOptions? = null) = navigate(LicensesRoute, navOptions)

fun NavGraphBuilder.settingsScreen(
    onBackClick: () -> Unit,
    onDownloadsClick: () -> Unit,
    onAddServerClick: () -> Unit,
    onLicensesClick: () -> Unit,
) {
    composable<SettingsRoute> { entry ->
        ScreenBackground {
            SettingsScreen(
                onBackClick = onBackClick,
                onDownloadsClick = onDownloadsClick,
                onAddServerClick = onAddServerClick,
                onLicensesClick = onLicensesClick,
                section = entry.toRoute<SettingsRoute>().section?.let(SettingsSection::valueOf),
            )
        }
    }
}

fun NavGraphBuilder.licensesScreen(onBackClick: () -> Unit) {
    composable<LicensesRoute> {
        ScreenBackground {
            LicensesScreen(onBackClick = onBackClick)
        }
    }
}
