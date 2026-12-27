// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "Lemonn",
    platforms: [
        .macOS(.v14)
    ],
    products: [
        .executable(
            name: "Lemonn",
            targets: ["Lemonn"]
        )
    ],
    targets: [
        .executableTarget(
            name: "Lemonn",
            path: "Sources/Lemonn",
            linkerSettings: [
                .linkedFramework("AppKit"),
                .linkedFramework("SwiftUI"),
                .linkedFramework("UniformTypeIdentifiers"),
                .linkedFramework("ImageIO"),
                .linkedFramework("CoreImage"),
                .linkedFramework("PDFKit"),
                .linkedFramework("AVFoundation"),
                .linkedFramework("CoreMedia"),
                .linkedFramework("WebKit"),
                .linkedFramework("Carbon"),
                .linkedFramework("ServiceManagement"),
                .linkedFramework("Vision"),
                .linkedFramework("CryptoKit"),
                .linkedFramework("UserNotifications")
            ]
        ),
        .testTarget(
            name: "LemonnTests",
            dependencies: ["Lemonn"],
            path: "Tests/LemonnTests"
        )
    ]
)
