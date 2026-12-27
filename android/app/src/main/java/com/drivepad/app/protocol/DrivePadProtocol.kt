package com.drivepad.app.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

object DrivePadProtocolConstants {
    const val MAGIC_BYTE_0: Byte = 0x44 // 'D'
    const val MAGIC_BYTE_1: Byte = 0x50 // 'P'
    const val PROTOCOL_VERSION: Byte = 1
    const val PACKET_SIZE: Int = 48
    const val DEFAULT_UDP_PORT: Int = 47800
    const val DEFAULT_DISCOVERY_PORT: Int = 47801
    const val DEFAULT_TCP_PORT: Int = 47802
    const val BONJOUR_SERVICE_TYPE: String = "_drivepad._tcp."
    const val DPAD_CENTERED: Int = 0x0F

    const val FLAG_NEUTRAL_RESET: Int = 1 shl 0
    const val FLAG_STEERING_ACTIVE: Int = 1 shl 1
    const val FLAG_GYRO_ACTIVE: Int = 1 shl 2
    const val FLAG_HEARTBEAT: Int = 1 shl 3
    const val FLAG_TOUCHPAD_ACTIVE: Int = 1 shl 4
}

enum class DrivePadButton(val bitIndex: Int, val displayName: String) {
    A(0, "A / Cross"),
    B(1, "B / Circle"),
    X(2, "X / Square"),
    Y(3, "Y / Triangle"),
    LB(4, "LB / Gear Down"),
    RB(5, "RB / Gear Up"),
    BACK(6, "Back / View"),
    START(7, "Start / Menu"),
    GUIDE(8, "Guide"),
    L3(9, "L3"),
    R3(10, "R3"),
    ENGINE_START_STOP(11, "Engine Start/Stop"),
    INDICATOR_LEFT(12, "Left Indicator"),
    INDICATOR_RIGHT(13, "Right Indicator"),
    HAZARD_LIGHTS(14, "Hazard Lights"),
    HEADLIGHTS(15, "Headlights"),
    HORN(16, "Horn"),
    WIPERS(17, "Wipers"),
    CRUISE_CONTROL(18, "Cruise Control"),
    CAMERA_CYCLE(19, "Camera"),
    PARKING_BRAKE(20, "Parking Brake"),
    HANDBRAKE(21, "Handbrake"),
    ENGINE_BRAKE(22, "Engine Brake"),
    RETARDER_UP(23, "Retarder +"),
    RETARDER_DOWN(24, "Retarder -"),
    LOOK_LEFT(25, "Look Left"),
    LOOK_RIGHT(26, "Look Right"),
    DASHBOARD_NAV(27, "Dashboard Nav"),
    VEHICLE_RESET(28, "Vehicle Reset"),
    CUSTOM_1(29, "Custom 1"),
    CUSTOM_2(30, "Custom 2"),
    CUSTOM_3(31, "Custom 3");

    val bitMask: Int get() = 1 shl bitIndex
}

enum class DrivePadAxis(val id: String, val displayName: String, val isSigned: Boolean) {
    STEERING("steering", "Steering Wheel", true),
    LEFT_STICK_X("leftStickX", "Left Stick X", true),
    LEFT_STICK_Y("leftStickY", "Left Stick Y", true),
    RIGHT_STICK_X("rightStickX", "Right Stick X", true),
    RIGHT_STICK_Y("rightStickY", "Right Stick Y", true),
    ACCELERATOR("accelerator", "Accelerator Pedal", false),
    BRAKE("brake", "Brake Pedal", false),
    LEFT_TRIGGER("leftTrigger", "Left Trigger (LT)", false),
    RIGHT_TRIGGER("rightTrigger", "Right Trigger (RT)", false);

    companion object {
        fun fromId(id: String): DrivePadAxis? = entries.firstOrNull { it.id == id }
    }
}

data class DrivePadInputState(
    val flags: Int = 0,
    val sessionId: Long = 0L,
    val sequence: Long = 0L,
    val timestampMicros: Long = 0L,
    val buttons: Int = 0,
    val dpadHat: Int = DrivePadProtocolConstants.DPAD_CENTERED,
    val leftStickX: Float = 0f,
    val leftStickY: Float = 0f,
    val rightStickX: Float = 0f,
    val rightStickY: Float = 0f,
    val steering: Float = 0f,
    val accelerator: Float = 0f,
    val brake: Float = 0f,
    val leftTrigger: Float = 0f,
    val rightTrigger: Float = 0f
) {
    companion object {
        val NEUTRAL = DrivePadInputState(flags = DrivePadProtocolConstants.FLAG_NEUTRAL_RESET)
    }
}

/**
 * Zero-allocation binary packet encoder/decoder matching protocol/PROTOCOL.md bit-for-bit.
 */
class DrivePadPacketCodec {
    private val encodeBuffer = ByteArray(DrivePadProtocolConstants.PACKET_SIZE)
    private val byteBuffer = ByteBuffer.wrap(encodeBuffer).order(ByteOrder.LITTLE_ENDIAN)

    fun encodeIntoReusableBuffer(state: DrivePadInputState): ByteArray {
        byteBuffer.clear()
        byteBuffer.put(DrivePadProtocolConstants.MAGIC_BYTE_0)
        byteBuffer.put(DrivePadProtocolConstants.MAGIC_BYTE_1)
        byteBuffer.put(DrivePadProtocolConstants.PROTOCOL_VERSION)
        byteBuffer.put(state.flags.toByte())

        byteBuffer.putInt(state.sessionId.toInt())
        byteBuffer.putInt(state.sequence.toInt())
        byteBuffer.putLong(state.timestampMicros)
        byteBuffer.putInt(state.buttons)
        byteBuffer.put(state.dpadHat.toByte())
        byteBuffer.put(0)

        byteBuffer.putShort(quantizeSigned(state.leftStickX))
        byteBuffer.putShort(quantizeSigned(state.leftStickY))
        byteBuffer.putShort(quantizeSigned(state.rightStickX))
        byteBuffer.putShort(quantizeSigned(state.rightStickY))
        byteBuffer.putShort(quantizeSigned(state.steering))

        byteBuffer.putShort(quantizeUnsigned(state.accelerator).toShort())
        byteBuffer.putShort(quantizeUnsigned(state.brake).toShort())
        byteBuffer.putShort(quantizeUnsigned(state.leftTrigger).toShort())
        byteBuffer.putShort(quantizeUnsigned(state.rightTrigger).toShort())

        val crc = crc32(encodeBuffer, 44)
        byteBuffer.putInt(crc)
        return encodeBuffer
    }

    fun encodeCopy(state: DrivePadInputState): ByteArray {
        return encodeIntoReusableBuffer(state).copyOf()
    }

    companion object {
        private val crcTable: IntArray = IntArray(256) { index ->
            var c = index
            repeat(8) {
                c = if ((c and 1) != 0) {
                    (0xEDB88320.toInt() xor (c ushr 1))
                } else {
                    c ushr 1
                }
            }
            c
        }

        fun crc32(bytes: ByteArray, count: Int): Int {
            var crc = -1 // 0xFFFFFFFF
            for (i in 0 until count) {
                val b = bytes[i].toInt() and 0xFF
                val idx = (crc xor b) and 0xFF
                crc = crcTable[idx] xor (crc ushr 8)
            }
            return crc.inv()
        }

        fun quantizeSigned(value: Float): Short {
            val clamped = value.coerceIn(-1f, 1f)
            return kotlin.math.round(clamped * 32767f).toInt().toShort()
        }

        fun dequantizeSigned(raw: Short): Float {
            if (raw == Short.MIN_VALUE) return -1f
            return (raw.toFloat() / 32767f).coerceIn(-1f, 1f)
        }

        fun quantizeUnsigned(value: Float): Int {
            val clamped = value.coerceIn(0f, 1f)
            return kotlin.math.round(clamped * 65535f).toInt().coerceIn(0, 65535)
        }

        fun dequantizeUnsigned(raw: Int): Float {
            return ((raw and 0xFFFF).toFloat() / 65535f).coerceIn(0f, 1f)
        }

        fun decode(bytes: ByteArray): DrivePadInputState {
            require(bytes.size == DrivePadProtocolConstants.PACKET_SIZE) {
                "Invalid packet length: ${bytes.size}"
            }
            require(
                bytes[0] == DrivePadProtocolConstants.MAGIC_BYTE_0 &&
                    bytes[1] == DrivePadProtocolConstants.MAGIC_BYTE_1
            ) { "Invalid magic bytes" }
            require(bytes[2] == DrivePadProtocolConstants.PROTOCOL_VERSION) {
                "Unsupported version: ${bytes[2]}"
            }

            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val expectedCrc = buf.getInt(44)
            val actualCrc = crc32(bytes, 44)
            require(expectedCrc == actualCrc) {
                "CRC mismatch: expected=$expectedCrc actual=$actualCrc"
            }

            return DrivePadInputState(
                flags = bytes[3].toInt() and 0xFF,
                sessionId = buf.getInt(4).toLong() and 0xFFFFFFFFL,
                sequence = buf.getInt(8).toLong() and 0xFFFFFFFFL,
                timestampMicros = buf.getLong(12),
                buttons = buf.getInt(20),
                dpadHat = bytes[24].toInt() and 0xFF,
                leftStickX = dequantizeSigned(buf.getShort(26)),
                leftStickY = dequantizeSigned(buf.getShort(28)),
                rightStickX = dequantizeSigned(buf.getShort(30)),
                rightStickY = dequantizeSigned(buf.getShort(32)),
                steering = dequantizeSigned(buf.getShort(34)),
                accelerator = dequantizeUnsigned(buf.getShort(36).toInt()),
                brake = dequantizeUnsigned(buf.getShort(38).toInt()),
                leftTrigger = dequantizeUnsigned(buf.getShort(40).toInt()),
                rightTrigger = dequantizeUnsigned(buf.getShort(42).toInt())
            )
        }
    }
}
