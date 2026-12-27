package com.drivepad.app.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.drivepad.app.data.AppUpdateInfo
import com.drivepad.app.data.AppUpdater
import com.drivepad.app.data.DeviceDiscoveryManager
import com.drivepad.app.data.DrivePadRepository
import com.drivepad.app.data.DrivePadSessionHolder
import com.drivepad.app.data.LayoutJsonCodec
import com.drivepad.app.domain.model.AppSettings
import com.drivepad.app.domain.model.ConnectionStatus
import com.drivepad.app.domain.model.ControllerLayout
import com.drivepad.app.domain.model.ControllerPresetId
import com.drivepad.app.domain.model.DiscoveredHost
import com.drivepad.app.domain.model.PresetFactory
import com.drivepad.app.input.GyroscopeSteeringSensor
import com.drivepad.app.input.HapticFeedbackController
import com.drivepad.app.input.LiveControllerStateAccumulator
import com.drivepad.app.protocol.DrivePadProtocolConstants
import com.drivepad.app.service.DrivePadConnectionService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class DrivePadViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = DrivePadRepository(application)
    private val discoveryManager = DeviceDiscoveryManager(application)
    private val networkClient = DrivePadSessionHolder.networkClient

    val stateAccumulator: LiveControllerStateAccumulator = DrivePadSessionHolder.stateAccumulator
    val gyroSensor = GyroscopeSteeringSensor(application)
    val haptics = HapticFeedbackController(application)

    val layouts: StateFlow<List<ControllerLayout>> = repository.layoutsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, PresetFactory.allDefaultLayouts())

    val activeLayoutId: StateFlow<String> = repository.activeLayoutIdFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, "preset_ets2")

    val recentLayoutIds: StateFlow<List<String>> = repository.recentLayoutIdsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, listOf("preset_ets2"))

    val settings: StateFlow<AppSettings> = repository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val activeLayout: StateFlow<ControllerLayout> = combine(layouts, activeLayoutId) { list, activeId ->
        list.firstOrNull { it.id == activeId } ?: list.firstOrNull() ?: PresetFactory.createPresetLayout(ControllerPresetId.ETS2)
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        PresetFactory.createPresetLayout(ControllerPresetId.ETS2)
    )

    val discoveredHosts: StateFlow<List<DiscoveredHost>> = discoveryManager.hosts
    val connectionStatus: StateFlow<ConnectionStatus> = networkClient.connectionStatus
    val latencyMs: StateFlow<Double?> = networkClient.latencyMs
    val packetsSent: StateFlow<Long> = networkClient.packetsSent

    private val _manualHostIp = MutableStateFlow("")
    val manualHostIp: StateFlow<String> = _manualHostIp.asStateFlow()

    private val _manualTcpPort = MutableStateFlow(DrivePadProtocolConstants.DEFAULT_TCP_PORT.toString())
    val manualTcpPort: StateFlow<String> = _manualTcpPort.asStateFlow()

    private val _pairingPin = MutableStateFlow("")
    val pairingPin: StateFlow<String> = _pairingPin.asStateFlow()

    private val _isGameplayActive = MutableStateFlow(false)
    val isGameplayActive: StateFlow<Boolean> = _isGameplayActive.asStateFlow()

    private val _updateInfo = MutableStateFlow<AppUpdateInfo?>(null)
    val updateInfo: StateFlow<AppUpdateInfo?> = _updateInfo.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _isDownloadingUpdate = MutableStateFlow(false)
    val isDownloadingUpdate: StateFlow<Boolean> = _isDownloadingUpdate.asStateFlow()

    private val _updateProgress = MutableStateFlow(0f)
    val updateProgress: StateFlow<Float> = _updateProgress.asStateFlow()

    private val _updateStatusMessage = MutableStateFlow<String?>(null)
    val updateStatusMessage: StateFlow<String?> = _updateStatusMessage.asStateFlow()

    private val _showUpdatePrompt = MutableStateFlow(false)
    val showUpdatePrompt: StateFlow<Boolean> = _showUpdatePrompt.asStateFlow()

    private val _isUpdateNotificationVisible = MutableStateFlow(false)
    val isUpdateNotificationVisible: StateFlow<Boolean> = _isUpdateNotificationVisible.asStateFlow()

    @Volatile
    private var activeInputFlags: Int = 0
    @Volatile
    private var lastSteeringActiveFlag: Boolean = false
    @Volatile
    private var lastGyroActiveFlag: Boolean = false
    @Volatile
    private var lastTouchpadActiveFlag: Boolean = false
    private val layoutSaveMutex = Mutex()

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            val (ip, port, pin) = repository.loadLastConnection()
            _manualHostIp.value = ip
            _manualTcpPort.value = port.toString()
            _pairingPin.value = pin
        }

        // Keep Foreground Service synchronized with connection state so switching apps never drops Wi-Fi pairing.
        viewModelScope.launch {
            connectionStatus.collect { status ->
                val app = getApplication<Application>()
                when (status) {
                    is ConnectionStatus.Connected -> DrivePadConnectionService.start(app, status.hostName)
                    is ConnectionStatus.Disconnected -> DrivePadConnectionService.stop(app)
                    else -> Unit
                }
            }
        }

        discoveryManager.startDiscovery(viewModelScope)
        checkForUpdates(silent = true)
    }

    fun setManualHostIp(ip: String) {
        _manualHostIp.value = ip
    }

    fun setManualTcpPort(port: String) {
        _manualTcpPort.value = port
    }

    fun setPairingPin(pin: String) {
        _pairingPin.value = pin
    }

    fun updateActiveFlags(
        steeringActive: Boolean = lastSteeringActiveFlag,
        gyroActive: Boolean = lastGyroActiveFlag,
        touchpadActive: Boolean = lastTouchpadActiveFlag
    ) {
        lastSteeringActiveFlag = steeringActive
        lastGyroActiveFlag = gyroActive
        lastTouchpadActiveFlag = touchpadActive
        var f = 0
        if (steeringActive) f = f or DrivePadProtocolConstants.FLAG_STEERING_ACTIVE
        if (gyroActive) f = f or DrivePadProtocolConstants.FLAG_GYRO_ACTIVE
        if (touchpadActive || activeLayout.value.presetId == ControllerPresetId.TOUCHPAD) {
            f = f or DrivePadProtocolConstants.FLAG_TOUCHPAD_ACTIVE
        }
        activeInputFlags = f
    }

    fun notifyInputChanged() {
        networkClient.notifyInputChanged()
    }

    fun connectToHost(hostIp: String, tcpPort: Int, pin: String) {
        val cleanIp = hostIp.trim()
        if (cleanIp.isEmpty()) return
        _manualHostIp.value = cleanIp
        _manualTcpPort.value = tcpPort.toString()
        _pairingPin.value = pin

        viewModelScope.launch {
            repository.saveLastConnection(cleanIp, tcpPort, pin)
            val deviceId = repository.getOrCreateDeviceId()
            networkClient.connect(
                scope = viewModelScope,
                hostAddress = cleanIp,
                tcpPort = tcpPort,
                deviceId = deviceId,
                pin = pin.trim(),
                activeLayoutProvider = { activeLayout.value },
                packetRateProvider = { settings.value.packetRateHz },
                autoReconnectProvider = { settings.value.autoReconnect },
                stateProvider = {
                    stateAccumulator.buildSnapshot(
                        sessionId = 0L,
                        sequence = 0L,
                        timestampMicros = 0L,
                        flags = activeInputFlags
                    )
                }
            )
        }
    }

    fun disconnect() {
        stateAccumulator.clearAll()
        viewModelScope.launch(Dispatchers.IO) {
            networkClient.disconnect()
        }
        DrivePadConnectionService.stop(getApplication())
    }

    fun selectLayout(layoutId: String) {
        viewModelScope.launch {
            repository.markLayoutUsed(layoutId)
            val chosen = layouts.value.firstOrNull { it.id == layoutId }
                ?: PresetFactory.allDefaultLayouts().firstOrNull { it.id == layoutId }
            if (chosen != null) {
                val hasWheel = chosen.controls.any { it.type == com.drivepad.app.domain.model.ControlType.STEERING_WHEEL }
                val wheelGyro = chosen.controls.any { it.steeringConfig.gyroSteeringEnabled }
                val isTouchpad = chosen.presetId == ControllerPresetId.TOUCHPAD
                updateActiveFlags(steeringActive = hasWheel, gyroActive = wheelGyro, touchpadActive = isTouchpad)
                viewModelScope.launch(Dispatchers.IO) {
                    networkClient.sendLayoutSync(chosen)
                }
            }
        }
    }

    fun launchGameplay(layoutId: String) {
        selectLayout(layoutId)
        _isGameplayActive.value = true
    }

    fun exitGameplay() {
        _isGameplayActive.value = false
        stateAccumulator.clearAll()
        viewModelScope.launch(Dispatchers.IO) {
            networkClient.sendNeutralImmediate()
        }
        gyroSensor.stop()
    }

    fun saveLayout(layout: ControllerLayout) {
        viewModelScope.launch(Dispatchers.IO) {
            layoutSaveMutex.withLock {
                repository.saveLayout(layout)
                if (layout.id == activeLayoutId.value) {
                    networkClient.sendLayoutSync(layout)
                }
            }
        }
    }

    fun duplicateLayout(layout: ControllerLayout, newName: String) {
        viewModelScope.launch {
            val copy = repository.duplicateLayout(layout, newName)
            repository.markLayoutUsed(copy.id)
        }
    }

    fun deleteLayout(layoutId: String) {
        viewModelScope.launch {
            repository.deleteLayout(layoutId)
        }
    }

    fun resetPresetToDefault(presetId: ControllerPresetId) {
        viewModelScope.launch {
            repository.saveLayout(PresetFactory.createPresetLayout(presetId))
        }
    }

    fun exportLayoutJson(layout: ControllerLayout): String =
        LayoutJsonCodec.encodeSingleLayout(layout)

    fun importLayoutJson(json: String, onResult: (Result<ControllerLayout>) -> Unit) {
        viewModelScope.launch {
            val res = runCatching { repository.importLayoutJson(json) }
            onResult(res)
        }
    }

    fun updateSettings(updated: AppSettings) {
        viewModelScope.launch {
            repository.updateSettings(updated)
        }
    }

    fun calibrateGyro() {
        gyroSensor.calibrateCenter()
        haptics.click(settings.value.hapticFeedback)
    }

    fun setActiveWheelGyroEnabled(enabled: Boolean) {
        val current = activeLayout.value
        var changed = false
        val updatedControls = current.controls.map { ctrl ->
            if (ctrl.type == com.drivepad.app.domain.model.ControlType.STEERING_WHEEL &&
                ctrl.steeringConfig.gyroSteeringEnabled != enabled) {
                changed = true
                ctrl.copy(steeringConfig = ctrl.steeringConfig.copy(gyroSteeringEnabled = enabled))
            } else {
                ctrl
            }
        }
        if (changed) {
            saveLayout(current.copy(controls = updatedControls))
        }
        if (enabled) {
            gyroSensor.calibrateCenter()
        }
    }

    fun checkForUpdates(silent: Boolean = false) {
        if (_isCheckingUpdate.value) return
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            if (!silent) _updateStatusMessage.value = "Checking GitHub Releases..."
            val app = getApplication<Application>()
            val res = AppUpdater.checkForUpdate(app)
            res.onSuccess { info ->
                _updateInfo.value = info
                if (info.isUpdateAvailable) {
                    val snoozed = silent && repository.isUpdateSnoozed(info.releaseTag)
                    _updateStatusMessage.value = "Update ${info.releaseTag} available (current v${info.currentVersion})"
                    if (!snoozed) {
                        _showUpdatePrompt.value = true
                        _isUpdateNotificationVisible.value = true
                        AppUpdater.showUpdateNotification(app, info)
                    } else {
                        _showUpdatePrompt.value = false
                        _isUpdateNotificationVisible.value = false
                    }
                } else {
                    repository.clearUpdateSnooze()
                    AppUpdater.clearUpdateArtifactsAndNotification(app)
                    _showUpdatePrompt.value = false
                    _isUpdateNotificationVisible.value = false
                    _updateStatusMessage.value = if (!silent) {
                        "You are on the latest version (v${info.currentVersion})"
                    } else {
                        null
                    }
                }
            }.onFailure { err ->
                if (!silent) {
                    _updateStatusMessage.value = "Update check failed: ${err.message}"
                }
            }
            _isCheckingUpdate.value = false
        }
    }

    fun remindLaterForUpdate() {
        val tag = _updateInfo.value?.releaseTag
        _showUpdatePrompt.value = false
        _isUpdateNotificationVisible.value = false
        AppUpdater.clearUpdateArtifactsAndNotification(getApplication())
        if (!tag.isNullOrBlank()) {
            viewModelScope.launch {
                repository.snoozeUpdate(tag)
            }
        }
    }

    fun openUpdatePromptIfAvailable() {
        if (_updateInfo.value?.isUpdateAvailable == true) {
            _showUpdatePrompt.value = true
            _isUpdateNotificationVisible.value = true
        } else {
            checkForUpdates(silent = false)
        }
    }

    fun downloadAndInstallUpdate(context: Context) {
        val info = _updateInfo.value ?: return
        if (_isDownloadingUpdate.value || info.apkDownloadUrl.isBlank()) return

        viewModelScope.launch {
            _isDownloadingUpdate.value = true
            _updateProgress.value = 0f
            _updateStatusMessage.value = "Downloading ${info.releaseTag}..."
            val res = AppUpdater.downloadApk(context, info.apkDownloadUrl) { p ->
                _updateProgress.value = p
            }
            res.onSuccess { apk ->
                _updateStatusMessage.value = "Launching Android installer..."
                _showUpdatePrompt.value = false
                AppUpdater.installApk(context, apk)
            }.onFailure { err ->
                _updateStatusMessage.value = "Download failed: ${err.message}"
            }
            _isDownloadingUpdate.value = false
        }
    }

    fun onAppPaused() {
        // Safely neutralize inputs when app goes to background, WITHOUT dropping the paired Wi-Fi connection.
        stateAccumulator.clearAll()
        viewModelScope.launch(Dispatchers.IO) {
            networkClient.sendNeutralImmediate()
        }
        gyroSensor.stop()
    }

    override fun onCleared() {
        super.onCleared()
        discoveryManager.stopDiscovery()
        // Do NOT disconnect networkClient here if user only rotated/backgrounded;
        // DrivePadConnectionService.onTaskRemoved() disconnects cleanly when removed from Recents.
        gyroSensor.stop()
    }
}
