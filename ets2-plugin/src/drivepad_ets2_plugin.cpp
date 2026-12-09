/**
 * DrivePad ETS2 Native Input SDK Plugin (drivepad_ets2.dll)
 *
 * Receives 48-byte DrivePad binary UDP input packets on 127.0.0.1:47805
 * from the macOS DrivePad Companion and registers a generic bindable
 * controller ("DrivePad Virtual Wheel") inside Euro Truck Simulator 2 / ATS
 * via SCS_INPUT_DEVICE_TYPE_generic.
 */

#ifndef WINVER
#  define WINVER 0x0601
#endif
#ifndef _WIN32_WINNT
#  define _WIN32_WINNT 0x0601
#endif
#define WIN32_LEAN_AND_MEAN

#include <winsock2.h>
#include <ws2tcpip.h>
#include <windows.h>

#include <stdint.h>
#include <string.h>

#include "scssdk_input.h"
#include "eurotrucks2/scssdk_eut2.h"
#include "eurotrucks2/scssdk_input_eut2.h"
#include "amtrucks/scssdk_ats.h"
#include "amtrucks/scssdk_input_ats.h"

namespace {

constexpr uint16_t DRIVEPAD_PLUGIN_UDP_PORT = 47805;
constexpr size_t   DRIVEPAD_PACKET_SIZE     = 48;
constexpr uint8_t  DRIVEPAD_MAGIC_0         = 0x44; // 'D'
constexpr uint8_t  DRIVEPAD_MAGIC_1         = 0x50; // 'P'
constexpr uint8_t  DRIVEPAD_VERSION         = 1;
constexpr uint8_t  DRIVEPAD_FLAG_NEUTRAL    = 1 << 0;
constexpr ULONGLONG STALE_TIMEOUT_MS        = 500;

constexpr unsigned AXIS_COUNT   = 9;
constexpr unsigned DPAD_COUNT   = 4;
constexpr unsigned BUTTON_COUNT = 32;
constexpr unsigned TOTAL_INPUTS = AXIS_COUNT + DPAD_COUNT + BUTTON_COUNT;

// CRC-32 (IEEE 802.3) matching DrivePadPacketCodec on macOS and Android.
static uint32_t g_crc_table[256];
static bool g_crc_initialized = false;

static void init_crc32() {
    if (g_crc_initialized) return;
    for (uint32_t i = 0; i < 256; ++i) {
        uint32_t c = i;
        for (int b = 0; b < 8; ++b) {
            c = (c & 1u) ? (0xEDB88320u ^ (c >> 1)) : (c >> 1);
        }
        g_crc_table[i] = c;
    }
    g_crc_initialized = true;
}

static uint32_t compute_crc32(const uint8_t* data, size_t len) {
    uint32_t crc = 0xFFFFFFFFu;
    for (size_t i = 0; i < len; ++i) {
        crc = g_crc_table[(crc ^ data[i]) & 0xFFu] ^ (crc >> 8);
    }
    return crc ^ 0xFFFFFFFFu;
}

static inline uint16_t read_u16_le(const uint8_t* p, size_t off) {
    return static_cast<uint16_t>(p[off]) | (static_cast<uint16_t>(p[off + 1]) << 8);
}

static inline int16_t read_i16_le(const uint8_t* p, size_t off) {
    return static_cast<int16_t>(read_u16_le(p, off));
}

static inline uint32_t read_u32_le(const uint8_t* p, size_t off) {
    return static_cast<uint32_t>(p[off])
        | (static_cast<uint32_t>(p[off + 1]) << 8)
        | (static_cast<uint32_t>(p[off + 2]) << 16)
        | (static_cast<uint32_t>(p[off + 3]) << 24);
}

static inline float dequantize_signed(int16_t raw) {
    if (raw == -32768) return -1.0f;
    float v = static_cast<float>(raw) / 32767.0f;
    if (v < -1.0f) return -1.0f;
    if (v > 1.0f) return 1.0f;
    return v;
}

static inline float dequantize_unsigned(uint16_t raw) {
    float v = static_cast<float>(raw) / 65535.0f;
    if (v < 0.0f) return 0.0f;
    if (v > 1.0f) return 1.0f;
    return v;
}

struct DrivePadPluginContext {
    SOCKET sock = INVALID_SOCKET;
    bool wsa_initialized = false;
    bool has_received_packet = false;
    uint32_t last_sequence = 0;
    ULONGLONG last_packet_tick_ms = 0;

    float axes[AXIS_COUNT] = {};
    uint8_t dpad[DPAD_COUNT] = {};
    uint32_t buttons = 0;

    unsigned emit_cursor = 0;
    scs_log_t logger = nullptr;
};

static DrivePadPluginContext g_ctx;

static void reset_to_neutral(DrivePadPluginContext& ctx) {
    memset(ctx.axes, 0, sizeof(ctx.axes));
    memset(ctx.dpad, 0, sizeof(ctx.dpad));
    ctx.buttons = 0;
}

static bool decode_packet(const uint8_t* buf, size_t len, DrivePadPluginContext& ctx) {
    if (len != DRIVEPAD_PACKET_SIZE) return false;
    if (buf[0] != DRIVEPAD_MAGIC_0 || buf[1] != DRIVEPAD_MAGIC_1) return false;
    if (buf[2] != DRIVEPAD_VERSION) return false;

    const uint32_t expected_crc = read_u32_le(buf, 44);
    const uint32_t actual_crc = compute_crc32(buf, 44);
    if (expected_crc != actual_crc) return false;

    const uint8_t flags = buf[3];
    const uint32_t seq = read_u32_le(buf, 8);

    if (ctx.has_received_packet) {
        const int32_t delta = static_cast<int32_t>(seq - ctx.last_sequence);
        if (delta <= 0 && (flags & DRIVEPAD_FLAG_NEUTRAL) == 0) {
            return false;
        }
    }
    ctx.has_received_packet = true;
    ctx.last_sequence = seq;
    ctx.last_packet_tick_ms = GetTickCount64();

    if (flags & DRIVEPAD_FLAG_NEUTRAL) {
        reset_to_neutral(ctx);
        return true;
    }

    ctx.buttons = read_u32_le(buf, 20);
    const uint8_t hat = buf[24];
    ctx.dpad[0] = (hat == 0 || hat == 1 || hat == 7) ? 1 : 0; // Up
    ctx.dpad[1] = (hat == 3 || hat == 4 || hat == 5) ? 1 : 0; // Down
    ctx.dpad[2] = (hat == 5 || hat == 6 || hat == 7) ? 1 : 0; // Left
    ctx.dpad[3] = (hat == 1 || hat == 2 || hat == 3) ? 1 : 0; // Right

    ctx.axes[0] = dequantize_signed(read_i16_le(buf, 34));   // Steering [-1, 1]
    ctx.axes[1] = dequantize_unsigned(read_u16_le(buf, 36)); // Accelerator [0, 1]
    ctx.axes[2] = dequantize_unsigned(read_u16_le(buf, 38)); // Brake [0, 1]
    ctx.axes[3] = dequantize_signed(read_i16_le(buf, 26));   // Left Stick X
    ctx.axes[4] = dequantize_signed(read_i16_le(buf, 28));   // Left Stick Y
    ctx.axes[5] = dequantize_signed(read_i16_le(buf, 30));   // Right Stick X
    ctx.axes[6] = dequantize_signed(read_i16_le(buf, 32));   // Right Stick Y
    ctx.axes[7] = dequantize_unsigned(read_u16_le(buf, 40)); // Left Trigger [0, 1]
    ctx.axes[8] = dequantize_unsigned(read_u16_le(buf, 42)); // Right Trigger [0, 1]
    return true;
}

static void drain_udp_socket(DrivePadPluginContext& ctx) {
    if (ctx.sock == INVALID_SOCKET) return;

    uint8_t buf[128];
    for (int i = 0; i < 64; ++i) {
        const int received = recvfrom(ctx.sock, reinterpret_cast<char*>(buf), sizeof(buf), 0, nullptr, nullptr);
        if (received <= 0) break;
        decode_packet(buf, static_cast<size_t>(received), ctx);
    }

    if (ctx.has_received_packet) {
        const ULONGLONG now = GetTickCount64();
        if (now - ctx.last_packet_tick_ms > STALE_TIMEOUT_MS) {
            reset_to_neutral(ctx);
        }
    }
}

static bool init_udp_socket(DrivePadPluginContext& ctx) {
    WSADATA wsa;
    if (WSAStartup(MAKEWORD(2, 2), &wsa) != 0) {
        return false;
    }
    ctx.wsa_initialized = true;

    SOCKET s = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP);
    if (s == INVALID_SOCKET) return false;

    BOOL reuse = TRUE;
    setsockopt(s, SOL_SOCKET, SO_REUSEADDR, reinterpret_cast<const char*>(&reuse), sizeof(reuse));

    u_long non_blocking = 1;
    ioctlsocket(s, FIONBIO, &non_blocking);

    sockaddr_in addr;
    memset(&addr, 0, sizeof(addr));
    addr.sin_family = AF_INET;
    addr.sin_port = htons(DRIVEPAD_PLUGIN_UDP_PORT);
    addr.sin_addr.s_addr = htonl(INADDR_ANY);

    if (bind(s, reinterpret_cast<sockaddr*>(&addr), sizeof(addr)) == SOCKET_ERROR) {
        closesocket(s);
        return false;
    }

    ctx.sock = s;
    return true;
}

static void shutdown_udp_socket(DrivePadPluginContext& ctx) {
    if (ctx.sock != INVALID_SOCKET) {
        closesocket(ctx.sock);
        ctx.sock = INVALID_SOCKET;
    }
    if (ctx.wsa_initialized) {
        WSACleanup();
        ctx.wsa_initialized = false;
    }
}

SCSAPI_VOID input_active_callback(const scs_u8_t active, const scs_context_t context) {
    auto* ctx = static_cast<DrivePadPluginContext*>(context);
    if (!ctx) return;
    if (active == 0) {
        reset_to_neutral(*ctx);
    }
}

SCSAPI_RESULT input_event_callback(scs_input_event_t* const event_info, const scs_u32_t flags, const scs_context_t context) {
    auto* ctx = static_cast<DrivePadPluginContext*>(context);
    if (!ctx || !event_info) return SCS_RESULT_not_found;

    if (flags & SCS_INPUT_EVENT_CALLBACK_FLAG_first_in_frame) {
        drain_udp_socket(*ctx);
        ctx->emit_cursor = 0;
    }

    if (ctx->emit_cursor >= TOTAL_INPUTS) {
        return SCS_RESULT_not_found;
    }

    const unsigned idx = ctx->emit_cursor++;
    event_info->input_index = idx;

    if (idx < AXIS_COUNT) {
        event_info->value_float.value = ctx->axes[idx];
    } else if (idx < AXIS_COUNT + DPAD_COUNT) {
        event_info->value_bool.value = ctx->dpad[idx - AXIS_COUNT] ? 1 : 0;
    } else {
        const unsigned btn = idx - (AXIS_COUNT + DPAD_COUNT);
        event_info->value_bool.value = ((ctx->buttons >> btn) & 1u) ? 1 : 0;
    }

    return SCS_RESULT_ok;
}

// Per SCS SDK rules: display_name allows only English letters, digits, underscore, space, dot.
static const scs_input_device_input_t kDrivePadInputs[TOTAL_INPUTS] = {
    // 9 Analog Axes
    {"steering",      "Steering Wheel",       SCS_VALUE_TYPE_float, 0},
    {"accelerator",   "Accelerator Pedal",    SCS_VALUE_TYPE_float, 0},
    {"brake",         "Brake Pedal",          SCS_VALUE_TYPE_float, 0},
    {"left_stick_x",  "Left Stick X",         SCS_VALUE_TYPE_float, 0},
    {"left_stick_y",  "Left Stick Y",         SCS_VALUE_TYPE_float, 0},
    {"right_stick_x", "Right Stick X",        SCS_VALUE_TYPE_float, 0},
    {"right_stick_y", "Right Stick Y",        SCS_VALUE_TYPE_float, 0},
    {"left_trigger",  "Left Trigger",         SCS_VALUE_TYPE_float, 0},
    {"right_trigger", "Right Trigger",        SCS_VALUE_TYPE_float, 0},

    // 4 D-Pad Directions
    {"dpad_up",       "DPad Up",              SCS_VALUE_TYPE_bool,  0},
    {"dpad_down",     "DPad Down",            SCS_VALUE_TYPE_bool,  0},
    {"dpad_left",     "DPad Left",            SCS_VALUE_TYPE_bool,  0},
    {"dpad_right",    "DPad Right",           SCS_VALUE_TYPE_bool,  0},

    // 32 Digital Buttons matching DrivePadProtocol bitmask
    {"btn_a",             "Button A",            SCS_VALUE_TYPE_bool, 0},
    {"btn_b",             "Button B",            SCS_VALUE_TYPE_bool, 0},
    {"btn_x",             "Button X",            SCS_VALUE_TYPE_bool, 0},
    {"btn_y",             "Button Y",            SCS_VALUE_TYPE_bool, 0},
    {"btn_lb",            "Gear Down LB",        SCS_VALUE_TYPE_bool, 0},
    {"btn_rb",            "Gear Up RB",          SCS_VALUE_TYPE_bool, 0},
    {"btn_back",          "Back View",           SCS_VALUE_TYPE_bool, 0},
    {"btn_start",         "Start Menu",          SCS_VALUE_TYPE_bool, 0},
    {"btn_guide",         "Guide",               SCS_VALUE_TYPE_bool, 0},
    {"btn_l3",            "L3",                  SCS_VALUE_TYPE_bool, 0},
    {"btn_r3",            "R3",                  SCS_VALUE_TYPE_bool, 0},
    {"btn_engine",        "Engine Start Stop",   SCS_VALUE_TYPE_bool, 0},
    {"btn_ind_left",      "Left Indicator",      SCS_VALUE_TYPE_bool, 0},
    {"btn_ind_right",     "Right Indicator",     SCS_VALUE_TYPE_bool, 0},
    {"btn_hazard",        "Hazard Lights",       SCS_VALUE_TYPE_bool, 0},
    {"btn_headlights",    "Headlights",          SCS_VALUE_TYPE_bool, 0},
    {"btn_horn",          "Horn",                SCS_VALUE_TYPE_bool, 0},
    {"btn_wipers",        "Wipers",              SCS_VALUE_TYPE_bool, 0},
    {"btn_cruise",        "Cruise Control",      SCS_VALUE_TYPE_bool, 0},
    {"btn_camera",        "Camera Cycle",        SCS_VALUE_TYPE_bool, 0},
    {"btn_park_brake",    "Parking Brake",       SCS_VALUE_TYPE_bool, 0},
    {"btn_handbrake",     "Handbrake",           SCS_VALUE_TYPE_bool, 0},
    {"btn_engine_brake",  "Engine Brake",        SCS_VALUE_TYPE_bool, 0},
    {"btn_retarder_up",   "Retarder Up",         SCS_VALUE_TYPE_bool, 0},
    {"btn_retarder_down", "Retarder Down",       SCS_VALUE_TYPE_bool, 0},
    {"btn_look_left",     "Look Left",           SCS_VALUE_TYPE_bool, 0},
    {"btn_look_right",    "Look Right",          SCS_VALUE_TYPE_bool, 0},
    {"btn_dash_nav",      "Dashboard Nav",       SCS_VALUE_TYPE_bool, 0},
    {"btn_vehicle_reset", "Vehicle Reset",       SCS_VALUE_TYPE_bool, 0},
    {"btn_custom_1",      "Custom 1",            SCS_VALUE_TYPE_bool, 0},
    {"btn_custom_2",      "Custom 2",            SCS_VALUE_TYPE_bool, 0},
    {"btn_custom_3",      "Custom 3",            SCS_VALUE_TYPE_bool, 0},
};

} // namespace

extern "C" {

SCSAPI_RESULT scs_input_init(const scs_u32_t version, const scs_input_init_params_t* const params) {
    if (version != SCS_INPUT_VERSION_1_00) {
        return SCS_RESULT_unsupported;
    }

    const auto* version_params = static_cast<const scs_input_init_params_v100_t*>(params);
    if (!version_params) return SCS_RESULT_generic_error;

    init_crc32();
    memset(&g_ctx, 0, sizeof(g_ctx));
    g_ctx.sock = INVALID_SOCKET;
    g_ctx.logger = version_params->common.log;

    if (!init_udp_socket(g_ctx)) {
        if (g_ctx.logger) {
            g_ctx.logger(SCS_LOG_TYPE_error, "[DrivePad] Failed to bind UDP port 47805");
        }
        return SCS_RESULT_generic_error;
    }

    scs_input_device_t device_info;
    memset(&device_info, 0, sizeof(device_info));
    device_info.name = "drivepad";
    device_info.display_name = "DrivePad Virtual Wheel";
    device_info.type = SCS_INPUT_DEVICE_TYPE_generic;
    device_info.input_count = TOTAL_INPUTS;
    device_info.inputs = kDrivePadInputs;
    device_info.callback_context = &g_ctx;
    device_info.input_active_callback = input_active_callback;
    device_info.input_event_callback = input_event_callback;

    if (version_params->register_device(&device_info) != SCS_RESULT_ok) {
        if (g_ctx.logger) {
            g_ctx.logger(SCS_LOG_TYPE_error, "[DrivePad] Failed to register SCS input device");
        }
        shutdown_udp_socket(g_ctx);
        return SCS_RESULT_generic_error;
    }

    if (g_ctx.logger) {
        g_ctx.logger(SCS_LOG_TYPE_message, "[DrivePad] DrivePad Virtual Wheel registered (UDP 47805)");
    }
    return SCS_RESULT_ok;
}

SCSAPI_VOID scs_input_shutdown(void) {
    shutdown_udp_socket(g_ctx);
}

BOOL APIENTRY DllMain(HMODULE, DWORD, LPVOID) {
    return TRUE;
}

} // extern "C"
