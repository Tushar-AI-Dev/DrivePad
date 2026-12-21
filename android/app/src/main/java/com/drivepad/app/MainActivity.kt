package com.drivepad.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.drivepad.app.data.AppUpdater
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
        val openUpdate = intent?.getBooleanExtra(AppUpdater.EXTRA_OPEN_UPDATE_PROMPT, false) == true
        setContent {
            DrivePadTheme {
                val vm: DrivePadViewModel = viewModel()
                viewModelRef = vm
                LaunchedEffect(openUpdate) {
                    if (openUpdate) vm.openUpdatePromptIfAvailable()
                }
                DrivePadRootApp(vm)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(AppUpdater.EXTRA_OPEN_UPDATE_PROMPT, false)) {
            viewModelRef?.openUpdatePromptIfAvailable()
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
    val showUpdatePrompt by viewModel.showUpdatePrompt.collectAsState()
    val updateInfo by viewModel.updateInfo.collectAsState()
    val isDownloadingUpdate by viewModel.isDownloadingUpdate.collectAsState()
    val updateProgress by viewModel.updateProgress.collectAsState()
    val updateStatusMessage by viewModel.updateStatusMessage.collectAsState()
    val context = LocalContext.current

    if (isGameplayActive) {
        BackHandler { viewModel.exitGameplay() }
        GameplayScreen(viewModel = viewModel)
        return
    }

    val avail = updateInfo
    if (showUpdatePrompt && avail != null && avail.isUpdateAvailable) {
        AlertDialog(
            onDismissRequest = { if (!isDownloadingUpdate) viewModel.remindLaterForUpdate() },
            title = { Text("New Update Available: ${avail.releaseTag}", fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        updateStatusMessage
                            ?: "DrivePad ${avail.releaseTag} is ready (you are on v${avail.currentVersion}). Update now for the latest controllers, fixes, and performance."
                    )
                    if (isDownloadingUpdate) {
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(progress = { updateProgress }, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.downloadAndInstallUpdate(context) },
                    enabled = !isDownloadingUpdate
                ) {
                    Text(if (isDownloadingUpdate) "Downloading..." else "Update Now")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.remindLaterForUpdate() },
                    enabled = !isDownloadingUpdate
                ) {
                    Text("Remind Me Later")
                }
            }
        )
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
                        label = {
                            Text(
                                text = tab.label,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 11.sp
                            )
                        }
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
