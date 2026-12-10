package com.drivepad.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.drivepad.app.data.DeviceDiscoveryManager
import com.drivepad.app.data.DrivePadNetworkClient
import com.drivepad.app.data.DrivePadRepository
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
import com.drivepad.app.protocol.DrivePadInputState
import com.drivepad.app.protocol.DrivePadProtocolConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DrivePadViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = DrivePadRepository(application)
    private val discoveryManager = DeviceDiscoveryManager(application)
    private val networkClient = DrivePadNetworkClient()

    val stateAccumulator = LiveControllerStateAccumulator()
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

    @Volatile
    private var activeInputFlags: Int = 0

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            val (ip, port, pin) = repository.loadLastConnection()
            _manualHostIp.value = ip
            _manualTcpPort.value = port.toString()
            _pairingPin.value = pin
        }
        discoveryManager.startDiscovery(viewModelScope)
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

    fun updateActiveFlags(steeringActive: Boolean, gyroActive: Boolean) {
        var f = 0
        if (steeringActive) f = f or DrivePadProtocolConstants.FLAG_STEERING_ACTIVE
        if (gyroActive) f = f or DrivePadProtocolConstants.FLAG_GYRO_ACTIVE
        activeInputFlags = f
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
                activeLayout = activeLayout.value,
                packetRateHz = settings.value.packetRateHz,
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
        networkClient.disconnect()
    }

    fun selectLayout(layoutId: String) {
        viewModelScope.launch {
            repository.markLayoutUsed(layoutId)
            val chosen = layouts.value.firstOrNull { it.id == layoutId }
            if (chosen != null) {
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
            repository.saveLayout(layout)
            if (layout.id == activeLayoutId.value) {
                networkClient.sendLayoutSync(layout)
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

    fun onAppPaused() {
        stateAccumulator.clearAll()
        viewModelScope.launch(Dispatchers.IO) {
            networkClient.sendNeutralImmediate()
        }
        gyroSensor.stop()
    }

    override fun onCleared() {
        super.onCleared()
        discoveryManager.stopDiscovery()
        networkClient.disconnect()
        gyroSensor.stop()
    }
}
