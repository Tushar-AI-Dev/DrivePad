using System.Runtime.InteropServices;
using DrivePad.Core.Models;

namespace DrivePad.Core.Backends;

/// <summary>
/// Queries Windows XInput (xinput1_4.dll / xinput9_1_0.dll) and WinMM Joystick API (winmm.dll)
/// to list currently connected virtual or physical controllers on the PC.
/// </summary>
public static partial class WindowsControllerProbe
{
    private const uint ErrorSuccess = 0;

    [StructLayout(LayoutKind.Sequential)]
    private struct XINPUT_GAMEPAD
    {
        public ushort WButtons;
        public byte BLeftTrigger;
        public byte BRightTrigger;
        public short SThumbLX;
        public short SThumbLY;
        public short SThumbRX;
        public short SThumbRY;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct XINPUT_STATE
    {
        public uint DwPacketNumber;
        public XINPUT_GAMEPAD Gamepad;
    }

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    private struct JOYCAPSW
    {
        public ushort WMid;
        public ushort WPid;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 32)]
        public string SzPname;
        public uint WXmin;
        public uint WXmax;
        public uint WYmin;
        public uint WYmax;
        public uint WZmin;
        public uint WZmax;
        public uint WNumButtons;
        public uint WPeriodMin;
        public uint WPeriodMax;
        public uint WRmin;
        public uint WRmax;
        public uint WUmin;
        public uint WUmax;
        public uint WVmin;
        public uint WVmax;
        public uint WCaps;
        public uint WMaxAxes;
        public uint WNumAxes;
        public uint WMaxButtons;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 32)]
        public string SzRegKey;
        [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 260)]
        public string SzOEMVxD;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct JOYINFOEX
    {
        public uint DwSize;
        public uint DwFlags;
        public uint DwXpos;
        public uint DwYpos;
        public uint DwZpos;
        public uint DwRpos;
        public uint DwUpos;
        public uint DwVpos;
        public uint DwButtons;
        public uint DwButtonNumber;
        public uint DwPOV;
        public uint DwReserved1;
        public uint DwReserved2;
    }

    [DllImport("xinput1_4.dll", EntryPoint = "XInputGetState")]
    private static extern uint XInputGetState14(uint dwUserIndex, ref XINPUT_STATE pState);

    [DllImport("xinput9_1_0.dll", EntryPoint = "XInputGetState")]
    private static extern uint XInputGetState910(uint dwUserIndex, ref XINPUT_STATE pState);

    [DllImport("winmm.dll")]
    private static extern uint joyGetNumDevs();

    [DllImport("winmm.dll", CharSet = CharSet.Unicode)]
    private static extern uint joyGetDevCapsW(UIntPtr uJoyID, ref JOYCAPSW pjc, uint cbjc);

    [DllImport("winmm.dll")]
    private static extern uint joyGetPosEx(uint uJoyID, ref JOYINFOEX pji);

    public static List<DetectedSystemController> EnumerateDetectedControllers()
    {
        var results = new List<DetectedSystemController>();
        if (!OperatingSystem.IsWindows())
        {
            return results;
        }

        // 1. Probe XInput slots 0..3 (covers ViGEm Virtual Xbox 360 and physical Xbox controllers)
        for (uint slot = 0; slot < 4; slot++)
        {
            var state = new XINPUT_STATE();
            uint rc;
            try
            {
                rc = XInputGetState14(slot, ref state);
            }
            catch (DllNotFoundException)
            {
                try { rc = XInputGetState910(slot, ref state); }
                catch { break; }
            }

            if (rc == ErrorSuccess)
            {
                results.Add(new DetectedSystemController(
                    Id: $"xinput-{slot}",
                    Name: $"XInput Controller (Slot {slot + 1})",
                    Source: "XInput",
                    Transport: "Xbox 360 / ViGEmBus",
                    VendorId: 0x045E,
                    ProductId: 0x028E));
            }
        }

        // 2. Probe WinMM / DirectInput joysticks
        try
        {
            uint maxDevs = Math.Min(16u, joyGetNumDevs());
            for (uint id = 0; id < maxDevs; id++)
            {
                var info = new JOYINFOEX { DwSize = (uint)Marshal.SizeOf<JOYINFOEX>(), DwFlags = 0xFF };
                if (joyGetPosEx(id, ref info) != ErrorSuccess)
                {
                    continue;
                }

                var caps = new JOYCAPSW();
                if (joyGetDevCapsW((UIntPtr)id, ref caps, (uint)Marshal.SizeOf<JOYCAPSW>()) == ErrorSuccess)
                {
                    string name = string.IsNullOrWhiteSpace(caps.SzPname)
                        ? $"Windows Joystick #{id + 1}"
                        : caps.SzPname;
                    results.Add(new DetectedSystemController(
                        Id: $"winmm-{id}",
                        Name: name,
                        Source: "WinMM / DirectInput",
                        Transport: $"{caps.WNumAxes} Axes / {caps.WNumButtons} Buttons",
                        VendorId: caps.WMid,
                        ProductId: caps.WPid));
                }
            }
        }
        catch
        {
            // Ignore WinMM probe failure
        }

        return results;
    }
}
