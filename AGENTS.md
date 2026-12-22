# AGENTS.md

Guidelines and architecture reference for coding agents and contributors working on **JFX VNC** (`jfxvnc` 2.x).

## Project Overview

JFX VNC is a lightweight, high-performance Java 21 VNC / RFB (3.3–3.8) remote desktop client built on **Netty 4.1**.

- **`master`** is the active **2.x** development line (`2.0.0-SNAPSHOT`, min Java 21).
- **`1.x`** is the Java 8 maintenance branch (`1.2.1-SNAPSHOT`). Do not backport 2.x breaking changes to `1.x` unless explicitly requested.

## Tech Stack & Toolchain

- **Java**: 21 (`--release 21`)
- **Build**: Multi-module Apache Maven 3.9+ managed via **`mise`** (`mise.toml`)
- **Transport**: Netty `4.1.x` (`io.netty:netty-handler`)
- **UI Modules**: OpenJFX `23.0.2` (latest JDK 21-compatible release) and pure Java Swing (`java.desktop`)
- **Logging**: `org.slf4j:slf4j-api` (`slf4j-simple` at runtime/test only)
- **Testing**: JUnit 5 (`junit-jupiter`) + Netty `EmbeddedChannel` & loopback `MockVncServer`
- **Formatting**: Spotless (`spotless-maven-plugin`) with **Google Java Format**

### Minimal Dependencies Policy
Keep external runtime dependencies to an absolute minimum:
- `jfxvnc-net`: **only** `io.netty:netty-handler` and `org.slf4j:slf4j-api`. Never add UI, DI, bytecode, or utility frameworks.
- `jfxvnc-turbojpeg`: **only** `jfxvnc-net`, `net.java.dev.jna:jna`, and `org.slf4j:slf4j-api` (optional `ServiceLoader` SPI for native `libjpeg-turbo` Tight JPEG decoding).
- `jfxvnc-swing`: **only** `jfxvnc-net` and `org.slf4j:slf4j-api` (zero JavaFX dependencies).
- `jfxvnc-ui`: `jfxvnc-net`, `org.openjfx:javafx-controls`, and `org.slf4j:slf4j-api`.
- `jfxvnc-app`: `jfxvnc-ui`, `org.openjfx:javafx-fxml`, and `slf4j-simple` (runtime). Do not reintroduce DI frameworks such as `afterburner.fx`.

## Architecture & Module Boundaries

| Module | Responsibility | Key Entry Points |
|---|---|---|
| `jfxvnc-bom` | Maven Bill of Materials (`pom` packaging) managing versions for all published `org.jfxvnc` artifacts. | `jfxvnc-bom/pom.xml` |
| `jfxvnc-net` | Pure Java 21 RFB/VNC protocol codec, handshake, security, and Netty pipeline (**no UI dependencies**). | `org.jfxvnc.net.rfb.VncConnection`<br>`org.jfxvnc.net.rfb.render.ProtocolConfiguration`<br>`org.jfxvnc.net.rfb.render.RenderProtocol`<br>`org.jfxvnc.net.rfb.codec.ProtocolHandler` |
| `jfxvnc-turbojpeg` | Optional native `libjpeg-turbo` JPEG decoder for Tight encoding (auto-discovered via `JpegDecoderProvider` SPI, falls back to ImageIO). | `org.jfxvnc.turbojpeg.TurboJpegDecoderProvider`<br>`org.jfxvnc.turbojpeg.TurboJpegDecoder` |
| `jfxvnc-ui` | OpenJFX viewer components, property-backed configuration adapter, and FX input/clipboard handlers. | `org.jfxvnc.ui.control.VncImageView`<br>`org.jfxvnc.ui.service.VncRenderService`<br>`org.jfxvnc.ui.service.FxProtocolConfiguration` |
| `jfxvnc-swing` | Pure Java Swing viewer components (`DataBufferInt` framebuffer with coalesced dirty regions, `VolatileImage` caching, keyboard/pointer/clipboard handlers). | `org.jfxvnc.swing.control.VncPanel`<br>`org.jfxvnc.swing.control.VncFramebuffer`<br>`org.jfxvnc.swing.service.VncRenderService`<br>`org.jfxvnc.swing.SwingKeyButtonEventHandler` |
| `jfxvnc-app` | Standalone OpenJFX desktop VNC viewer application using lightweight constructor-injected FXML views. | `org.jfxvnc.app.VncClientApp`<br>`org.jfxvnc.app.VncClientLauncher`<br>`org.jfxvnc.app.AppContext`<br>`org.jfxvnc.app.presentation.FxmlView` |
| `jfxvnc-sample` | Standalone sample and demo clients showcasing `jfxvnc-net`, `jfxvnc-swing`, and `jfxvnc-ui`. | `org.jfxvnc.sample.SwingVncApp`<br>`org.jfxvnc.sample.SwingDemo`<br>`org.jfxvnc.sample.SampleVncClient` |

## Build, Verification & Simulation Commands

All toolchain versions are pinned in `mise.toml`. Run commands through `mise` (or directly with `mvn` when Java 21 + Maven 3.9 are on `PATH`):

```shell
mise install            # Install pinned Java 21 and Maven 3.9
mise trust              # Trust mise.toml if prompted
mise run build          # Compile and package all modules + shaded app JAR (skip tests)
mise run test           # Run all JUnit 5 unit and RFB 3.8 loopback simulation tests
mise run sim-test       # Run only the end-to-end RFB 3.8 loopback simulation test
mise run sim            # Start local Netty RFB 3.8 mock server on 127.0.0.1:5900 (Security: NONE)
mise run format         # Format all Java files with Spotless (Google Java Format)
mise run format-check   # Verify formatting without modifying files
mise run sbom           # Generate CycloneDX 1.6 SBOM (target/bom.json and target/bom.xml)
mise run verify         # Full clean + test + package + SBOM build
mise run run            # Build and launch the standalone OpenJFX viewer
mise run run-swing      # Launch the pure Java Swing demo viewer
```

Before finishing any change, run `mise run format-check` (or `mise run format`) and `mise run verify`.

## Code Style & Performance Guidelines

- **Formatting**: Enforced via Spotless (`googleJavaFormat`, `removeUnusedImports`, `formatAnnotations`). Run `mise run format` after edits.
- **No Copyright Headers**: Do not add license/copyright header blocks to Java source files (license terms live in root `LICENSE` and `NOTICE`).
- **Modern Java 21**:
  - Prefer `record`s for immutable protocol values, events, and rectangles (`PixelFormat`, `ProtocolVersion`, `FrameRect`, `ConnectInfoEvent`, `ImageRect` implementations, etc.).
  - Prefer `sealed interface` hierarchies and exhaustive pattern-matching `switch` expressions where types share a package (`ImageRect`, `HandshakeEvent`, `InputEvent`). Note: keep `--release 21` compatibility (do not use Java 22+ unnamed `_` patterns).
  - Use streams for small configuration/collection transforms, **never** inside per-pixel or per-tile codec loops.
- **Performance & Resource Discipline**:
  - **Netty `ByteBuf` ownership**: Every retained/allocated `ByteBuf` (in decoders, `ImageRect`, `ColourMapEvent`, etc.) must be released in a `finally` block by its consumer. Write directly to `out` in encoders without intermediate buffer allocations.
  - **Zero-allocation hot paths**: Avoid per-pixel or per-rect array/image allocations in `TightRectDecoder`, `RawRectDecoder`, `ZlibRectDecoder`, `RreRectDecoder`, `ZrleRectDecoder`, `HextileDecoder`, `CursorRectDecoder`, `VncFramebuffer`, and `VncImageView`.
  - **UI rendering**: Coalesce repaints on the EDT / FX Application Thread, track dirty regions, check `VolatileImage.getCapabilities().isAccelerated()`, and flush VRAM resources on disconnect / `removeNotify()`.

## Testing Guidelines

Keep the test suite focused, fast, and high-signal:

- **What to test**:
  1. Actual bugs and regressions (reproduce first, then fix).
  2. Non-obvious protocol/codec invariants (pixel format bit shifts, buffer `readerIndex` consumption, Tight/Zlib/ZRLE/RRE/Hextile framing, overlapping `CopyRect`, dirty-region coalescing, key mapping).
  3. End-to-end RFB 3.8 handshake and frame streaming via `MockVncServer` (`VncLoopbackSimulationTest`, `TightVncSimulationTest`).
- **What to avoid**:
  - Trivial getter/setter tests or brittle UI pixel-snapshot tests that require a live display.
  - External network dependencies in unit tests (always use `EmbeddedChannel` or localhost `MockVncServer` bound to ephemeral port `0`).
