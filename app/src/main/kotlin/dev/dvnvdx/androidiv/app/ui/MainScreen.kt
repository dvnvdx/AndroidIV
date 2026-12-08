package dev.dvnvdx.androidiv.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import dev.dvnvdx.androidiv.app.ui.screens.ArchiveScreen
import dev.dvnvdx.androidiv.app.ui.screens.HomeScreen
import dev.dvnvdx.androidiv.app.ui.screens.KeysScreen
import dev.dvnvdx.androidiv.app.ui.screens.OivScreen
import dev.dvnvdx.androidiv.app.ui.screens.SettingsScreen

sealed interface Screen {
    data object Home : Screen
    data object Oiv : Screen
    data object Keys : Screen
    data object Settings : Screen
    data class Archive(val path: String) : Screen
}

private enum class BottomDestination(
    val screen: Screen,
    val label: String,
    val icon: ImageVector,
) {
    Home(Screen.Home, "Home", Icons.Default.Home),
    Install(Screen.Oiv, "Install", Icons.Default.Extension),
    Keys(Screen.Keys, "Keys", Icons.Default.Key),
    Settings(Screen.Settings, "Settings", Icons.Default.Settings),
}

@Composable
fun MainScreen(viewModel: AppViewModel) {
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    val snackbarHostState = remember { SnackbarHostState() }

    val status = viewModel.statusMessage
    val error = viewModel.errorMessage
    LaunchedEffect(status, error) {
        val message = error ?: status ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.dismissMessage()
    }

    BackHandler(enabled = screen is Screen.Archive) {
        viewModel.closeArchive()
        screen = Screen.Home
    }

    BackHandler(
        enabled = screen is Screen.Oiv || screen is Screen.Keys || screen is Screen.Settings,
    ) {
        screen = Screen.Home
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            val showBar = screen is Screen.Home ||
                screen is Screen.Oiv ||
                screen is Screen.Keys ||
                screen is Screen.Settings
            if (showBar) {
                NavigationBar {
                    BottomDestination.entries.forEach { destination ->
                        NavigationBarItem(
                            selected = screen == destination.screen,
                            onClick = { screen = destination.screen },
                            icon = { Icon(destination.icon, contentDescription = null) },
                            label = { Text(destination.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val current = screen) {
                Screen.Home -> HomeScreen(
                    viewModel = viewModel,
                    onOpenArchive = { path -> screen = Screen.Archive(path) },
                    onNavigate = { target -> screen = target },
                )

                Screen.Oiv -> OivScreen(viewModel)

                Screen.Keys -> KeysScreen(viewModel)

                Screen.Settings -> SettingsScreen(viewModel)

                is Screen.Archive -> {
                    LaunchedEffect(current.path) {
                        if (viewModel.session?.path != current.path) {
                            viewModel.openArchive(current.path)
                        }
                    }
                    ArchiveScreen(
                        viewModel = viewModel,
                        onBack = {
                            viewModel.closeArchive()
                            screen = Screen.Home
                        },
                    )
                }
            }
        }
    }
}
