package com.drivepad.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.drivepad.app.domain.model.AppSettings
import com.drivepad.app.domain.model.ControllerLayout
import com.drivepad.app.domain.model.LayoutOrientation
import com.drivepad.app.domain.model.PresetFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import androidx.datastore.preferences.core.longPreferencesKey
import java.util.UUID

private val Context.drivePadDataStore by preferencesDataStore(name = "drivepad_prefs")

class DrivePadRepository(private val context: Context) {

    private object Keys {
        val LAYOUTS_JSON = stringPreferencesKey("layouts_json")
        val ACTIVE_LAYOUT_ID = stringPreferencesKey("active_layout_id")
        val RECENT_IDS_CSV = stringPreferencesKey("recent_layout_ids")
        val DEVICE_ID = stringPreferencesKey("device_id")

        val LAST_HOST_IP = stringPreferencesKey("last_host_ip")
        val LAST_TCP_PORT = intPreferencesKey("last_tcp_port")
        val LAST_PIN = stringPreferencesKey("last_pin")

        val HAPTICS = booleanPreferencesKey("haptic_feedback")
        val KEEP_AWAKE = booleanPreferencesKey("keep_screen_awake")
        val PACKET_RATE_HZ = intPreferencesKey("packet_rate_hz")
        val GYRO_DEAD_ZONE = floatPreferencesKey("gyro_dead_zone")
        val GYRO_SENSITIVITY = floatPreferencesKey("gyro_sensitivity")
        val STEERING_SENSITIVITY = floatPreferencesKey("steering_sensitivity")
        val STEERING_DEAD_ZONE = floatPreferencesKey("steering_dead_zone")
        val STICK_SENSITIVITY = floatPreferencesKey("stick_sensitivity")
        val STICK_DEAD_ZONE = floatPreferencesKey("stick_dead_zone")
        val TOUCHPAD_SENSITIVITY = floatPreferencesKey("touchpad_sensitivity")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val SHOW_TELEMETRY = booleanPreferencesKey("show_telemetry_overlay")
        val PREFERRED_ORIENTATION = stringPreferencesKey("preferred_orientation")

        val UPDATE_SNOOZED_VERSION = stringPreferencesKey("update_snoozed_version")
        val UPDATE_SNOOZED_UNTIL_MS = longPreferencesKey("update_snoozed_until_ms")
    }

    val layoutsFlow: Flow<List<ControllerLayout>> = context.drivePadDataStore.data.map { prefs ->
        val raw = prefs[Keys.LAYOUTS_JSON]
        val defaults = PresetFactory.allDefaultLayouts()
        if (raw.isNullOrBlank()) {
            defaults
        } else {
            val saved = runCatching { LayoutJsonCodec.decodeLayouts(raw) }.getOrElse { defaults }
            val defaultsById = defaults.associateBy { it.id }
            val refreshed = saved.map { layout ->
                if (layout.id.startsWith("preset_") && layout.lastModifiedEpochMs == 0L) {
                    defaultsById[layout.id] ?: layout
                } else {
                    layout
                }
            }
            val existingIds = refreshed.map { it.id }.toSet()
            val missingDefaults = defaults.filterNot { it.id in existingIds }
            refreshed + missingDefaults
        }
    }

    val activeLayoutIdFlow: Flow<String> = context.drivePadDataStore.data.map { prefs ->
        prefs[Keys.ACTIVE_LAYOUT_ID] ?: "preset_ets2"
    }

    val recentLayoutIdsFlow: Flow<List<String>> = context.drivePadDataStore.data.map { prefs ->
        val csv = prefs[Keys.RECENT_IDS_CSV] ?: "preset_ets2,preset_racing,preset_xbox"
        csv.split(",").filter { it.isNotBlank() }
    }

    val settingsFlow: Flow<AppSettings> = context.drivePadDataStore.data.map { prefs ->
        AppSettings(
            hapticFeedback = prefs[Keys.HAPTICS] ?: true,
            keepScreenAwake = prefs[Keys.KEEP_AWAKE] ?: true,
            packetRateHz = prefs[Keys.PACKET_RATE_HZ] ?: 120,
            gyroDeadZone = prefs[Keys.GYRO_DEAD_ZONE] ?: 0.015f,
            gyroSensitivity = prefs[Keys.GYRO_SENSITIVITY] ?: 1.25f,
            steeringSensitivity = prefs[Keys.STEERING_SENSITIVITY] ?: 1.0f,
            steeringDeadZone = prefs[Keys.STEERING_DEAD_ZONE] ?: 0.02f,
            stickSensitivity = prefs[Keys.STICK_SENSITIVITY] ?: 1.25f,
            stickDeadZone = prefs[Keys.STICK_DEAD_ZONE] ?: 0.05f,
            touchpadSensitivity = prefs[Keys.TOUCHPAD_SENSITIVITY] ?: 1.15f,
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            showTelemetryOverlay = prefs[Keys.SHOW_TELEMETRY] ?: true,
            preferredOrientation = LayoutOrientation.entries.firstOrNull {
                it.name == prefs[Keys.PREFERRED_ORIENTATION]
            } ?: LayoutOrientation.LANDSCAPE
        )
    }

    suspend fun getOrCreateDeviceId(): String {
        val current = context.drivePadDataStore.data.first()[Keys.DEVICE_ID]
        if (!current.isNullOrBlank()) return current
        val created = UUID.randomUUID().toString()
        context.drivePadDataStore.edit { it[Keys.DEVICE_ID] = created }
        return created
    }

    suspend fun ensureSeeded() {
        context.drivePadDataStore.edit { prefs ->
            if (prefs[Keys.LAYOUTS_JSON].isNullOrBlank()) {
                prefs[Keys.LAYOUTS_JSON] = LayoutJsonCodec.encodeLayouts(PresetFactory.allDefaultLayouts())
            }
            if (prefs[Keys.ACTIVE_LAYOUT_ID].isNullOrBlank()) {
                prefs[Keys.ACTIVE_LAYOUT_ID] = "preset_ets2"
            }
        }
    }

    suspend fun saveLayout(layout: ControllerLayout) {
        val updatedLayout = layout.copy(lastModifiedEpochMs = System.currentTimeMillis())
        context.drivePadDataStore.edit { prefs ->
            val current = prefs[Keys.LAYOUTS_JSON]
                ?.let { runCatching { LayoutJsonCodec.decodeLayouts(it) }.getOrNull() }
                ?: PresetFactory.allDefaultLayouts()
            val mutable = current.toMutableList()
            val idx = mutable.indexOfFirst { it.id == updatedLayout.id }
            if (idx >= 0) {
                mutable[idx] = updatedLayout
            } else {
                mutable.add(updatedLayout)
            }
            prefs[Keys.LAYOUTS_JSON] = LayoutJsonCodec.encodeLayouts(mutable)
        }
    }

    suspend fun duplicateLayout(source: ControllerLayout, newName: String): ControllerLayout {
        val copy = source.copy(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = newName,
            lastModifiedEpochMs = System.currentTimeMillis()
        )
        saveLayout(copy)
        return copy
    }

    suspend fun deleteLayout(layoutId: String) {
        context.drivePadDataStore.edit { prefs ->
            val current = prefs[Keys.LAYOUTS_JSON]
                ?.let { runCatching { LayoutJsonCodec.decodeLayouts(it) }.getOrNull() }
                ?: PresetFactory.allDefaultLayouts()
            val filtered = current.filterNot { it.id == layoutId }
            prefs[Keys.LAYOUTS_JSON] = LayoutJsonCodec.encodeLayouts(filtered)
            if (prefs[Keys.ACTIVE_LAYOUT_ID] == layoutId) {
                prefs[Keys.ACTIVE_LAYOUT_ID] = filtered.firstOrNull()?.id ?: "preset_ets2"
            }
        }
    }

    suspend fun markLayoutUsed(layoutId: String) {
        context.drivePadDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_LAYOUT_ID] = layoutId
            val existing = (prefs[Keys.RECENT_IDS_CSV] ?: "")
                .split(",")
                .filter { it.isNotBlank() && it != layoutId }
            val next = (listOf(layoutId) + existing).take(5)
            prefs[Keys.RECENT_IDS_CSV] = next.joinToString(",")
        }
    }

    suspend fun importLayoutJson(json: String): ControllerLayout {
        val decoded = LayoutJsonCodec.decodeSingleLayout(json).copy(
            id = "imported_${UUID.randomUUID().toString().take(8)}",
            lastModifiedEpochMs = System.currentTimeMillis()
        )
        saveLayout(decoded)
        return decoded
    }

    suspend fun updateSettings(settings: AppSettings) {
        context.drivePadDataStore.edit { prefs ->
            prefs[Keys.HAPTICS] = settings.hapticFeedback
            prefs[Keys.KEEP_AWAKE] = settings.keepScreenAwake
            prefs[Keys.PACKET_RATE_HZ] = settings.packetRateHz
            prefs[Keys.GYRO_DEAD_ZONE] = settings.gyroDeadZone
            prefs[Keys.GYRO_SENSITIVITY] = settings.gyroSensitivity
            prefs[Keys.STEERING_SENSITIVITY] = settings.steeringSensitivity
            prefs[Keys.STEERING_DEAD_ZONE] = settings.steeringDeadZone
            prefs[Keys.STICK_SENSITIVITY] = settings.stickSensitivity
            prefs[Keys.STICK_DEAD_ZONE] = settings.stickDeadZone
            prefs[Keys.TOUCHPAD_SENSITIVITY] = settings.touchpadSensitivity
            prefs[Keys.AUTO_RECONNECT] = settings.autoReconnect
            prefs[Keys.SHOW_TELEMETRY] = settings.showTelemetryOverlay
            prefs[Keys.PREFERRED_ORIENTATION] = settings.preferredOrientation.name
        }
    }

    suspend fun saveLastConnection(ip: String, tcpPort: Int, pin: String) {
        context.drivePadDataStore.edit { prefs ->
            prefs[Keys.LAST_HOST_IP] = ip
            prefs[Keys.LAST_TCP_PORT] = tcpPort
            prefs[Keys.LAST_PIN] = pin
        }
    }

    suspend fun loadLastConnection(): Triple<String, Int, String> {
        val prefs = context.drivePadDataStore.data.first()
        return Triple(
            prefs[Keys.LAST_HOST_IP] ?: "",
            prefs[Keys.LAST_TCP_PORT] ?: 47802,
            prefs[Keys.LAST_PIN] ?: ""
        )
    }

    suspend fun snoozeUpdate(versionTag: String, durationMs: Long = 12L * 60 * 60 * 1000) {
        context.drivePadDataStore.edit { prefs ->
            prefs[Keys.UPDATE_SNOOZED_VERSION] = versionTag
            prefs[Keys.UPDATE_SNOOZED_UNTIL_MS] = System.currentTimeMillis() + durationMs
        }
    }

    suspend fun clearUpdateSnooze() {
        context.drivePadDataStore.edit { prefs ->
            prefs.remove(Keys.UPDATE_SNOOZED_VERSION)
            prefs.remove(Keys.UPDATE_SNOOZED_UNTIL_MS)
        }
    }

    suspend fun isUpdateSnoozed(versionTag: String): Boolean {
        val prefs = context.drivePadDataStore.data.first()
        val snoozedTag = prefs[Keys.UPDATE_SNOOZED_VERSION] ?: return false
        val until = prefs[Keys.UPDATE_SNOOZED_UNTIL_MS] ?: 0L
        return snoozedTag == versionTag && System.currentTimeMillis() < until
    }
}
