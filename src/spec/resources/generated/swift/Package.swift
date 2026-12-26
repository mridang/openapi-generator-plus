// swift-tools-version: 6.0
// SPDX-License-Identifier: Apache-2.0

import Foundation
import PackageDescription

/* Warnings are errors in the package's own debug builds (make, CI), switched on
   by SWIFT_SDK_STRICT_WARNINGS. They are not part of the manifest a consumer
   resolves: SwiftPM refuses to resolve a versioned dependency whose manifest
   carries unsafeFlags, so the flags exist only while the variable is set.
   Deprecation warnings stay warnings: the generated models reference their own
   deprecated members inside synthesized init/encode/decode methods, and Swift
   has no per-call suppression, so the build would fail wholesale whenever a
   property or schema is marked `deprecated: true`. `-Wwarning` downgrades the
   named diagnostic group back to a warning even with `-warnings-as-errors`
   set globally (Swift 5.10+). */
let strictSettings: [SwiftSetting] =
    ProcessInfo.processInfo.environment["SWIFT_SDK_STRICT_WARNINGS"] == nil
    ? []
    : [
        .unsafeFlags(
            [
                "-warnings-as-errors",
                "-Wwarning", "DeprecatedDeclaration"
            ],
            .when(configuration: .debug)
        )
    ]

/* The documentation plugin serves `make docs` alone, which sets SWIFT_SDK_DOCS. */
let documentation: [Package.Dependency] =
    ProcessInfo.processInfo.environment["SWIFT_SDK_DOCS"] == nil
    ? []
    : [.package(url: "https://github.com/swiftlang/swift-docc-plugin", from: "1.3.0")]

let package = Package(
    name: "PetstoreClient",
    platforms: [
        .macOS(.v13),
        .iOS(.v16),
        .tvOS(.v16),
        .watchOS(.v9)
    ],
    products: [
        .library(
            name: "PetstoreClient",
            targets: ["PetstoreClient"]
        )
    ],
    dependencies: [
        /* The logger of LoggingCallHook. SwiftPM has no optional dependency for a tools version
           6.0 manifest; swift-log is an API only and nothing is logged until that hook is set. */
        .package(url: "https://github.com/apple/swift-log", from: "1.6.0")
    ] + documentation + [
        /* Test-only: the integration tests run the containers through testcontainers-swift. */
        .package(url: "https://github.com/mridang/testcontainers-swift", from: "1.0.5"),
        /* Test-only: the trace-context tests configure a real OpenTelemetry
           SDK with an in-memory exporter so they exercise the propagator with
           an active span instead of asserting the no-op path twice. */
        .package(url: "https://github.com/open-telemetry/opentelemetry-swift", from: "1.13.0"),
        /* Test-only: the redirect tests serve HTTPS on a loopback port, and
           Foundation has no TLS server. Both packages are already built for
           testcontainers-swift (through async-http-client), so naming them
           adds no new code to the build. */
        .package(url: "https://github.com/apple/swift-nio", from: "2.65.0"),
        .package(url: "https://github.com/apple/swift-nio-ssl", from: "2.27.0")
    ],
    targets: [
        .target(
            name: "PetstoreClient",
            dependencies: [
                .product(name: "Logging", package: "swift-log")
            ],
            path: "Sources",
            swiftSettings: strictSettings
        ),
        .executableTarget(
            name: "Quickstart",
            dependencies: ["PetstoreClient"],
            path: "examples",
            swiftSettings: strictSettings
        ),
        .testTarget(
            name: "PetstoreClientTests",
            dependencies: [
                "PetstoreClient",
                .product(name: "Logging", package: "swift-log"),
                /* testcontainers-swift needs Docker and Process, which iOS, tvOS and watchOS lack; the
                   Docker-based tests are skipped there (containersSupported in TestContainersHelper). */
                .product(
                    name: "TestcontainersCore",
                    package: "testcontainers-swift",
                    condition: .when(platforms: [.macOS, .linux, .windows])
                ),
                .product(name: "OpenTelemetrySdk", package: "opentelemetry-swift"),
                .product(name: "InMemoryExporter", package: "opentelemetry-swift"),
                .product(name: "NIOCore", package: "swift-nio"),
                .product(name: "NIOPosix", package: "swift-nio"),
                .product(name: "NIOHTTP1", package: "swift-nio"),
                .product(name: "NIOSSL", package: "swift-nio-ssl")
            ],
            path: "Tests",
            exclude: ["Fixtures"]
        )
    ],
    // Swift 6 strict concurrency mode is enabled at the toolchain level
    // (swift 6.x targets); generated authenticator/AnyCodable templates
    // use class hierarchies + Any that aren't Sendable-compatible without
    // significant refactor. Keep on v5 mode for now.
    swiftLanguageModes: [.v5]
)
