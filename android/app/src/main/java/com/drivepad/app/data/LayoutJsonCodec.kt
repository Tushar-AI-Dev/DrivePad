package com.drivepad.app.data

import com.drivepad.app.domain.model.ControlElement
import com.drivepad.app.domain.model.ControlType
import com.drivepad.app.domain.model.ControllerLayout
import com.drivepad.app.domain.model.ControllerPresetId
import com.drivepad.app.domain.model.LayoutOrientation
import com.drivepad.app.domain.model.ResponseCurve
import com.drivepad.app.domain.model.SteeringConfig
import com.drivepad.app.domain.model.SteeringMode
import com.drivepad.app.protocol.DrivePadAxis
import com.drivepad.app.protocol.DrivePadButton
import org.json.JSONArray
import org.json.JSONObject

object LayoutJsonCodec {

    fun encodeLayouts(layouts: List<ControllerLayout>): String {
        val arr = JSONArray()
        layouts.forEach { arr.put(encodeLayoutToJson(it)) }
        return arr.toString()
    }

    fun decodeLayouts(json: String): List<ControllerLayout> {
        val arr = JSONArray(json)
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                add(decodeLayoutFromJson(arr.getJSONObject(i)))
            }
        }
    }

    fun encodeSingleLayout(layout: ControllerLayout): String =
        encodeLayoutToJson(layout).toString(2)

    fun decodeSingleLayout(json: String): ControllerLayout =
        decodeLayoutFromJson(JSONObject(json))

    private fun encodeLayoutToJson(layout: ControllerLayout): JSONObject {
        val obj = JSONObject()
        obj.put("id", layout.id)
        obj.put("name", layout.name)
        obj.put("presetId", layout.presetId.id)
        obj.put("orientation", layout.orientation.name)
        obj.put("lastModifiedEpochMs", layout.lastModifiedEpochMs)
        obj.put("gridSpacingNormalized", layout.gridSpacingNormalized.toDouble())

        val controlsArr = JSONArray()
        layout.controls.forEach { c ->
            val cObj = JSONObject()
            cObj.put("id", c.id)
            cObj.put("type", c.type.name)
            cObj.put("label", c.label)
            cObj.put("x", c.x.toDouble())
            cObj.put("y", c.y.toDouble())
            cObj.put("width", c.width.toDouble())
            cObj.put("height", c.height.toDouble())
            cObj.put("rotationDegrees", c.rotationDegrees.toDouble())
            cObj.put("colorHex", c.colorHex)
            cObj.put("accentColorHex", c.accentColorHex)
            cObj.put("opacity", c.opacity.toDouble())
            cObj.put("cornerRadiusDp", c.cornerRadiusDp.toDouble())
            c.primaryButton?.let { cObj.put("primaryButton", it.name) }
            c.axisX?.let { cObj.put("axisX", it.id) }
            c.axisY?.let { cObj.put("axisY", it.id) }
            cObj.put("toggleMode", c.toggleMode)
            cObj.put("reverseOnBrake", c.reverseOnBrake)

            val sc = JSONObject()
            sc.put("mode", c.steeringConfig.mode.name)
            sc.put("maxRotationDegrees", c.steeringConfig.maxRotationDegrees.toDouble())
            sc.put("sensitivity", c.steeringConfig.sensitivity.toDouble())
            sc.put("deadZone", c.steeringConfig.deadZone.toDouble())
            sc.put("responseCurve", c.steeringConfig.responseCurve.name)
            sc.put("returnToCenterEnabled", c.steeringConfig.returnToCenterEnabled)
            sc.put("returnToCenterSpeed", c.steeringConfig.returnToCenterSpeed.toDouble())
            sc.put("gyroSteeringEnabled", c.steeringConfig.gyroSteeringEnabled)
            sc.put("gyroSensitivity", c.steeringConfig.gyroSensitivity.toDouble())
            cObj.put("steeringConfig", sc)

            controlsArr.put(cObj)
        }
        obj.put("controls", controlsArr)
        return obj
    }

    private fun decodeLayoutFromJson(obj: JSONObject): ControllerLayout {
        val controlsArr = obj.optJSONArray("controls") ?: JSONArray()
        val controls = buildList(controlsArr.length()) {
            for (i in 0 until controlsArr.length()) {
                val c = controlsArr.getJSONObject(i)
                val scObj = c.optJSONObject("steeringConfig")
                val steeringConfig = if (scObj != null) {
                    SteeringConfig(
                        mode = SteeringMode.entries.firstOrNull { it.name == scObj.optString("mode") }
                            ?: SteeringMode.RELATIVE,
                        maxRotationDegrees = scObj.optDouble("maxRotationDegrees", 450.0).toFloat(),
                        sensitivity = scObj.optDouble("sensitivity", 1.0).toFloat(),
                        deadZone = scObj.optDouble("deadZone", 0.03).toFloat(),
                        responseCurve = ResponseCurve.entries.firstOrNull { it.name == scObj.optString("responseCurve") }
                            ?: ResponseCurve.SMOOTH,
                        returnToCenterEnabled = scObj.optBoolean("returnToCenterEnabled", true),
                        returnToCenterSpeed = scObj.optDouble("returnToCenterSpeed", 2.8).toFloat(),
                        gyroSteeringEnabled = scObj.optBoolean("gyroSteeringEnabled", false),
                        gyroSensitivity = scObj.optDouble("gyroSensitivity", 1.2).toFloat()
                    )
                } else {
                    SteeringConfig()
                }

                add(
                    ControlElement(
                        id = c.getString("id"),
                        type = ControlType.entries.firstOrNull { it.name == c.optString("type") }
                            ?: ControlType.BUTTON,
                        label = c.optString("label", "Control"),
                        x = c.optDouble("x", 0.5).toFloat(),
                        y = c.optDouble("y", 0.5).toFloat(),
                        width = c.optDouble("width", 0.12).toFloat(),
                        height = c.optDouble("height", 0.14).toFloat(),
                        rotationDegrees = c.optDouble("rotationDegrees", 0.0).toFloat(),
                        colorHex = c.optLong("colorHex", 0xFF1E2636),
                        accentColorHex = c.optLong("accentColorHex", 0xFF2EC7F5),
                        opacity = c.optDouble("opacity", 0.92).toFloat(),
                        cornerRadiusDp = c.optDouble("cornerRadiusDp", 16.0).toFloat(),
                        primaryButton = c.optString("primaryButton").takeIf { it.isNotEmpty() }
                            ?.let { name -> DrivePadButton.entries.firstOrNull { it.name == name } },
                        axisX = c.optString("axisX").takeIf { it.isNotEmpty() }
                            ?.let { DrivePadAxis.fromId(it) },
                        axisY = c.optString("axisY").takeIf { it.isNotEmpty() }
                            ?.let { DrivePadAxis.fromId(it) },
                        toggleMode = c.optBoolean("toggleMode", false),
                        reverseOnBrake = c.optBoolean("reverseOnBrake", false),
                        steeringConfig = steeringConfig
                    )
                )
            }
        }

        return ControllerLayout(
            id = obj.getString("id"),
            name = obj.optString("name", "Imported Layout"),
            presetId = ControllerPresetId.fromId(obj.optString("presetId", "custom")),
            orientation = LayoutOrientation.entries.firstOrNull { it.name == obj.optString("orientation") }
                ?: LayoutOrientation.LANDSCAPE,
            lastModifiedEpochMs = obj.optLong("lastModifiedEpochMs", System.currentTimeMillis()),
            gridSpacingNormalized = obj.optDouble("gridSpacingNormalized", 0.02).toFloat(),
            controls = controls
        )
    }
}
