package com.drivepad.app.data

import com.drivepad.app.input.LiveControllerStateAccumulator

/**
 * Process-scoped holder shared between DrivePadViewModel and DrivePadConnectionService
 * so Wi-Fi pairing stays alive across background/screen-off until explicitly disconnected
 * or removed from Recents.
 */
object DrivePadSessionHolder {
    val stateAccumulator = LiveControllerStateAccumulator()
    val networkClient = DrivePadNetworkClient()
}
