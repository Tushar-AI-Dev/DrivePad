import XCTest
import Foundation
@testable import DrivePadProtocol
@testable import DrivePadCore

final class DrivePadMacTests: XCTestCase {
    func testPacketEncodeDecodeRoundTrip() throws {
        let original = DrivePadInputPacket(
            flags: [.steeringActive, .gyroActive],
            sessionId: 0x12345678,
            sequence: 42,
            timestampMicros: 9_876_543_210,
            buttons: DrivePadButton.rb.bitMask | DrivePadButton.indicatorLeft.bitMask,
            dpadHat: 2,
            leftStickX: -0.5,
            leftStickY: 0.25,
            rightStickX: 0.75,
            rightStickY: -1.0,
            steering: -0.625,
            accelerator: 0.85,
            brake: 0.0,
            leftTrigger: 0.1,
            rightTrigger: 0.9
        )

        let data = DrivePadPacketCodec.encode(original)
        XCTAssertEqual(data.count, 48)
        XCTAssertEqual(data[0], 0x44)
        XCTAssertEqual(data[1], 0x50)
        XCTAssertEqual(data[2], 1)

        let decoded = try DrivePadPacketCodec.decode(data)
        XCTAssertEqual(decoded.flags, original.flags)
        XCTAssertEqual(decoded.sessionId, original.sessionId)
        XCTAssertEqual(decoded.sequence, original.sequence)
        XCTAssertEqual(decoded.timestampMicros, original.timestampMicros)
        XCTAssertEqual(decoded.buttons, original.buttons)
        XCTAssertEqual(decoded.dpadHat, original.dpadHat)
        XCTAssertEqual(decoded.steering, original.steering, accuracy: 0.0001)
        XCTAssertEqual(decoded.accelerator, original.accelerator, accuracy: 0.0001)
        XCTAssertEqual(decoded.brake, original.brake, accuracy: 0.0001)
        XCTAssertEqual(decoded.leftStickX, original.leftStickX, accuracy: 0.0001)
        XCTAssertEqual(decoded.rightStickY, original.rightStickY, accuracy: 0.0001)
    }

    func testCorruptedPacketFailsCRC() {
        let packet = DrivePadInputPacket(sequence: 1, steering: 0.5)
        var data = DrivePadPacketCodec.encode(packet)
        data[34] ^= 0xFF

        XCTAssertThrowsError(try DrivePadPacketCodec.decode(data)) { error in
            guard case PacketDecodeError.checksumMismatch = error else {
                return XCTFail("Expected checksumMismatch, got \(error)")
            }
        }
    }

    func testControlFrameCodecRoundTrip() throws {
        let req = ControlMessage.pairRequest(
            PairRequestPayload(
                deviceId: "pixel-9",
                deviceName: "Pixel 9 Pro",
                deviceModel: "Pixel 9 Pro",
                osVersion: "Android 15",
                pin: "482910"
            )
        )
        let ping = ControlMessage.ping(PingPayload(clientTimeMicros: 123456))

        var buffer = Data()
        buffer.append(try ControlFrameCodec.encode(req))
        buffer.append(try ControlFrameCodec.encode(ping))

        let decoded = try ControlFrameCodec.decodeFrames(from: &buffer)
        XCTAssertEqual(decoded, [req, ping])
        XCTAssertTrue(buffer.isEmpty)
    }

    func testUDPReceiverSequenceLossAndOutOfOrder() {
        let receiver = UDPInputReceiver()
        let p1 = DrivePadPacketCodec.encode(DrivePadInputPacket(sequence: 10, steering: 0.25))
        let p3 = DrivePadPacketCodec.encode(DrivePadInputPacket(sequence: 12, steering: 0.50))
        let p2Late = DrivePadPacketCodec.encode(DrivePadInputPacket(sequence: 11, steering: -0.90))

        receiver.ingestPacketData(p1)
        receiver.ingestPacketData(p3)
        receiver.ingestPacketData(p2Late)

        let (state, diag) = receiver.snapshot()
        XCTAssertEqual(diag.packetsReceived, 2)
        XCTAssertEqual(diag.packetsLost, 1)
        XCTAssertEqual(diag.packetsDroppedOutOfOrder, 1)
        XCTAssertEqual(state.steering, 0.50, accuracy: 0.0001)
    }

    func testHIDGamepadDescriptorReportLengthAndAxes() {
        let state = ControllerState(
            buttons: DrivePadButton.a.bitMask | DrivePadButton.horn.bitMask,
            dpadHat: 0,
            steering: -1.0,
            accelerator: 1.0,
            brake: 0.0
        )
        let report = HIDGamepadDescriptor.buildReport(state: state, mapping: .ets2Default)
        XCTAssertEqual(report.count, HIDGamepadDescriptor.reportLength)
        XCTAssertEqual(report[4], 0)
        // Steering mapped to X (bytes 5..6) -> -32767 (0x8001)
        let rawX = Int16(bitPattern: UInt16(report[5]) | (UInt16(report[6]) << 8))
        XCTAssertEqual(rawX, -32767)
    }

    func testSharedProtocolTestVectorsFile() throws {
        let vectorURL = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("protocol/test_vectors.json")
        let data = try Data(contentsOf: vectorURL)
        let json = try JSONSerialization.jsonObject(with: data) as? [String: Any]
        let vectors = try XCTUnwrap(json?["vectors"] as? [[String: Any]])
        XCTAssertEqual(vectors.count, 2)
    }

    func testETS2PluginRelayBackendLifecycleAndForwarding() async {
        let backend = ETS2PluginRelayBackend()
        XCTAssertEqual(backend.getStatus(), .disconnected)
        await backend.connect()
        XCTAssertTrue(backend.getStatus().isReady)

        let state = ControllerState(
            buttons: DrivePadButton.indicatorLeft.bitMask,
            steering: -0.35,
            accelerator: 0.75,
            brake: 0.0,
            isNeutralized: false
        )
        backend.updateState(state, mapping: .ets2Default)
        await backend.disconnect()
        XCTAssertEqual(backend.getStatus(), .disconnected)
    }

    func testMacAppUpdaterVersionComparison() {
        XCTAssertTrue(MacAppUpdater.isNewerVersion(candidate: "1.0.10", current: "1.0.9"))
        XCTAssertFalse(MacAppUpdater.isNewerVersion(candidate: "1.0.9", current: "1.0.9"))
        XCTAssertTrue(MacAppUpdater.isNewerVersion(candidate: "2.0.0", current: "1.9.9"))
        XCTAssertFalse(MacAppUpdater.isNewerVersion(candidate: "1.0.8", current: "1.0.9"))
    }

    @MainActor
    func testForzaProfileAndPresetRecommendation() {
        let forza = ControllerMappingProfile.forzaDefault
        XCTAssertEqual(forza.id, "forza_default")
        XCTAssertEqual(CompanionCoordinator.recommendedProfileId(forPreset: "forza"), "forza_default")
        XCTAssertEqual(CompanionCoordinator.recommendedProfileId(forPreset: "touchpad"), "touchpad_mouse")
        XCTAssertTrue(ControllerMappingProfile.touchpadMouse.cgEventRightStickMouseLookEnabled)
        XCTAssertTrue(ControllerMappingProfile.touchpadMouse.cgEventTriggersAsMouseClicks)
        XCTAssertTrue(forza.axisRules.contains(where: { $0.source == .steering && $0.targetHidAxis == .x }))
        XCTAssertTrue(forza.axisRules.contains(where: { $0.source == .accelerator && $0.targetHidAxis == .rz }))

        let touchEncoded = DrivePadPacketCodec.encode(
            DrivePadInputPacket(flags: [.touchpadActive], sequence: 5, rightStickX: 0.3, rightStickY: -0.2, rightTrigger: 1.0)
        )
        let touchDecoded = try? DrivePadPacketCodec.decode(touchEncoded)
        XCTAssertEqual(touchDecoded?.flags.contains(.touchpadActive), true)
    }
}
