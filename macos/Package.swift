// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "DrivePadMac",
    platforms: [
        .macOS(.v15)
    ],
    products: [
        .library(
            name: "DrivePadProtocol",
            targets: ["DrivePadProtocol"]
        ),
        .library(
            name: "DrivePadCore",
            targets: ["DrivePadCore"]
        ),
        .executable(
            name: "DrivePadMacApp",
            targets: ["DrivePadMacApp"]
        )
    ],
    targets: [
        .target(
            name: "DrivePadProtocol",
            dependencies: []
        ),
        .target(
            name: "DrivePadCore",
            dependencies: ["DrivePadProtocol"],
            linkerSettings: [
                .linkedFramework("Network"),
                .linkedFramework("IOKit"),
                .linkedFramework("CoreHID"),
                .linkedFramework("GameController"),
                .linkedFramework("CoreGraphics"),
                .linkedFramework("ApplicationServices")
            ]
        ),
        .executableTarget(
            name: "DrivePadMacApp",
            dependencies: ["DrivePadCore", "DrivePadProtocol"],
            linkerSettings: [
                .linkedFramework("SwiftUI"),
                .linkedFramework("AppKit")
            ]
        ),
        .testTarget(
            name: "DrivePadMacTests",
            dependencies: ["DrivePadProtocol", "DrivePadCore"]
        )
    ]
)
