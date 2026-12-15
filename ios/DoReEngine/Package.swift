// swift-tools-version: 6.0
// DoRe's engine in Swift: the iOS counterpart of the Kotlin engine in engine/. Plain Foundation and zlib,
// so `swift test` runs on Linux and macOS; the iPhone app adds PDFKit, Vision and ONNX Runtime on top.
import PackageDescription

let package = Package(
    name: "DoReEngine",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [.library(name: "DoReEngine", targets: ["DoReEngine"])],
    targets: [
        .systemLibrary(name: "CZlib", path: "Sources/CZlib"),
        .target(
            name: "DoReEngine",
            dependencies: ["CZlib"],
            resources: [.copy("Resources/knowledge")],
            swiftSettings: [.swiftLanguageMode(.v5)]
        ),
        .testTarget(
            name: "DoReEngineTests",
            dependencies: ["DoReEngine"],
            swiftSettings: [.swiftLanguageMode(.v5)]
        ),
    ]
)
