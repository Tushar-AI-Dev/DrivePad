package com.drivepad.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import com.drivepad.app.ui.DrivePadViewModel
import com.drivepad.app.ui.screens.ConnectionsScreen
import com.drivepad.app.ui.screens.GameplayScreen
import com.drivepad.app.ui.screens.HomeScreen
import com.drivepad.app.ui.screens.LayoutEditorScreen
import com.drivepad.app.ui.screens.MyControllersScreen
import com.drivepad.app.ui.screens.SettingsScreen
import com.drivepad.app.ui.theme.DrivePadColors
import com.drivepad.app.ui.theme.DrivePadTheme

enum class DrivePadTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Rounded.Home),
    CONTROLLERS("Controllers", Icons.Rounded.SportsEsports),
    EDITOR("Editor", Icons.Rounded.Edit),
    CONNECTIONS("Connections", Icons.Rounded.Wifi),
    SETTINGS("Settings", Icons.Rounded.Settings)
}

class MainActivity : ComponentActivity() {
    private var viewModelRef: DrivePadViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DrivePadTheme {
                val vm: DrivePadViewModel = viewModel()
                viewModelRef = vm
                DrivePadRootApp(vm)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        viewModelRef?.onAppPaused()
    }
}

@Composable
fun DrivePadRootApp(viewModel: DrivePadViewModel) {
    var activeTab by rememberSaveable { mutableStateOf(DrivePadTab.HOME) }
    val isGameplayActive by viewModel.isGameplayActive.collectAsState()

    if (isGameplayActive) {
        BackHandler { viewModel.exitGameplay() }
        GameplayScreen(viewModel = viewModel)
        return
    }

    Scaffold(
        containerColor = DrivePadColors.BgPrimary,
        bottomBar = {
            NavigationBar(containerColor = DrivePadColors.BgCard) {
                DrivePadTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (activeTab) {
                DrivePadTab.HOME -> HomeScreen(
                    viewModel = viewModel,
                    onNavigateToConnections = { activeTab = DrivePadTab.CONNECTIONS },
                    onNavigateToEditor = { activeTab = DrivePadTab.EDITOR }
                )
                DrivePadTab.CONTROLLERS -> MyControllersScreen(
                    viewModel = viewModel,
                    onOpenEditor = { activeTab = DrivePadTab.EDITOR }
                )
                DrivePadTab.EDITOR -> LayoutEditorScreen(viewModel = viewModel)
                DrivePadTab.CONNECTIONS -> ConnectionsScreen(viewModel = viewModel)
                DrivePadTab.SETTINGS -> SettingsScreen(viewModel = viewModel)
            }
        }
    }
}
