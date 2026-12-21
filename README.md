# JFX VNC
[![CI](https://github.com/comtel2000/jfxvnc/actions/workflows/ci.yml/badge.svg)](https://github.com/comtel2000/jfxvnc/actions/workflows/ci.yml)  [![Maven Central Version](https://img.shields.io/maven-central/v/org.jfxvnc/jfxvnc-parent)](https://central.sonatype.com/artifact/org.jfxvnc/jfxvnc-parent)  [![License](https://img.shields.io/badge/license-Apache_2-blue.svg)](https://www.apache.org/licenses/LICENSE-2.0)

JFX VNC 2.0 is a lightweight, high-performance Java 21 VNC/RFB remote desktop client built on [Netty](https://github.com/netty/netty). The core protocol module (`jfxvnc-net`) has **zero UI dependencies** (no JavaFX, no Swing), while dedicated viewer UI modules provide OpenJFX and pure Java Swing components.

## What's New in 2.x

> The Java 8 line remains available on the [`1.x`](https://github.com/comtel2000/jfxvnc/tree/1.x) maintenance branch.

### Architecture & Platform
- **Java 21 baseline & modern language features** — Upgraded from Java 8 to Java 21 (`--release 21`), refactoring immutable protocol values, events, and rects into Java `record`s and `sealed interface` hierarchies (`ImageRect`, `HandshakeEvent`, `InputEvent`) with exhaustive pattern-matching `switch` expressions.
- **Zero UI dependencies in `jfxvnc-net`** — Removed all JavaFX (`javafx.beans.*`) and `javax.*` dependencies from the core protocol module (`jfxvnc-net` now depends strictly on `netty-handler` and `slf4j-api`).
- **Minimal external dependencies** — Removed `afterburner.fx`, `javassist`, and `logback-classic`; upgraded Netty to `4.1.142.Final`, OpenJFX to `23.0.2`, SLF4J to `2.0.20`, and JUnit to `5.14.5`.
- **New `jfxvnc-swing` & `jfxvnc-sample` modules** — Added a pure Java Swing viewer (`VncPanel`, `VncFramebuffer` with coalesced dirty-region rendering and `VolatileImage` caching, `SwingKeyButtonEventHandler`, `SwingCutTextEventHandler`) and a sample module with a modern dark-themed Swing VNC client (`SwingVncApp`) and headless demo client (`SampleVncClient`).
- **Modern dark theme for `jfxvnc-app`** — Updated the standalone OpenJFX desktop viewer to a dark layout theme with lightweight constructor-injected FXML views.

### Protocol, Encodings & Performance
- **New encodings & color formats** — Added **ZRLE** (`ZrleRectDecoder`) and **RRE** (`RreRectDecoder`) decoders, fixed **16bpp (`RGB_555` / `RGB_565`)** pixel decoding, and added configurable frame-rate pacing (`targetFps`) and live connection stats (`VncStats`).
- **Netty pipeline & codec optimizations**:
  - Replaced three separate outbound input encoders (each allocating temporary `ByteBuf`s) with a single `@Sharable InputEventEncoder.INSTANCE` writing directly to `out`.
  - Converted `ProtocolHandler` to `ChannelInboundHandlerAdapter`, added pooled `ctx.alloc().buffer(...)` allocations, `WriteBufferWaterMark` backpressure, conditional `LoggingHandler`, shared `SslContext` with SNI, and deterministic `Inflater`/`ByteBuf` cleanup via `FrameDecoder.close()` on channel teardown.
  - Optimized `RawRectDecoder` (`readInt`/`readIntLE` + `writeMedium`, zero-copy `readRetainedSlice` for 8bpp), `CursorRectDecoder` (tight bitmask loops replacing nested `IntStream`), and `HextileDecoder` (primitive tile state + `writeMedium`/`setMedium`).

### Benchmarks (1.x vs. 2.x)

Measured with **JMH 1.37** (`mise run bench`, JDK 21, `-prof gc`) comparing 2.x codecs and outbound pipeline against faithful 1.x baselines on the same JVM and Netty pooled allocator:

| Benchmark | 1.x Latency (µs/op) | 2.x Latency (µs/op) | Speedup | 1.x Alloc (B/op) | 2.x Alloc (B/op) | Key Optimization |
|---|---:|---:|---:|---:|---:|---|
| **RAW 32bpp → 24bpp RGB (128×128)** | 99.40 | **17.88** | **5.56×** | 71.0 | **46.8** | `readIntLE`/`readInt` + `writeMedium`, no `byte[3]` |
| **RAW 8bpp (128×128)** | 0.179 | **0.029** | **6.17×** | 46.6 | 80.0 | Zero-copy `readRetainedSlice` (avoids 16 KB copy) |
| **Cursor 32×32 + bitmask** | 13.72 | **4.28** | **3.21×** | 7,646.6 | **38.5** | **199× less GC** — tight bitmask loops vs. nested `IntStream` |
| **Hextile 64×64 (16 mixed tiles)** | 29.75 | **6.04** | **4.93×** | 1,649.2 | **1,041.8** | **−37% GC** — primitive tile state + `writeMedium`/`setMedium` |
| **Input Pipeline (Pointer + Key)** | 0.740 | **0.491** | **1.51×** | 167.6 | **133.2** | **−21% GC** — single `@Sharable InputEventEncoder`, direct writes |

### Tooling, Testing & CI
- **Developer workflow (`mise` + Spotless)** — Pinned Java 21 / Maven 3.9 in `mise.toml`, added Google Java Format enforcement via Spotless, local RFB 3.8 `MockVncServer` simulation (`mise run sim`), JMH benchmarks (`mise run bench`), and expanded JUnit 5 test coverage (`>82%` in `jfxvnc-net`).
- **GitHub Actions & Maven Central** — Replaced legacy Travis CI with GitHub Actions workflows for CI, snapshot deployment, and Maven Central publishing (`central-publishing-maven-plugin`).

## Modules
- **`jfxvnc-net`** — Pure Java 21 RFB/VNC protocol codec and handler based on Netty (only Netty + SLF4J API)
- **`jfxvnc-ui`** — OpenJFX 23 VNC viewer components (`VncImageView`, `VncRenderService`, `FxProtocolConfiguration`)
- **`jfxvnc-swing`** — Pure Java Swing VNC viewer components (`VncPanel`, `VncFramebuffer`, `SwingKeyButtonEventHandler`, `SwingCutTextEventHandler`, `SwingVncImageView`, `VncRenderService`, zero JavaFX dependencies)
- **`jfxvnc-app`** — Standalone OpenJFX VNC viewer desktop application (zero DI framework dependencies)
- **`jfxvnc-sample`** — Sample and demo clients (`SwingVncApp`, `SwingDemo`, `SampleVncClient`)

## Supports
- RFB 3.3 to 3.8 protocol
- **ZRLE**, **Hextile**, **CopyRect**, **RRE**, **Zlib**, **RAW**, **Cursor**, and **Desktop Resize** encodings
- VNC Auth security and SSL/TLS
- 8bpp indexed, **16bpp (RGB555/RGB565)**, and 24bpp true color pixel formats
- Configurable frame-rate pacing (`targetFps`) and coalesced dirty-region rendering (`VncFramebuffer` + incremental `VolatileImage` uploads)
- Server/Client clipboard transfer (OpenJFX & Swing)
- Zoom, Fit-to-Window, Full screen, Ctrl+Alt+Del, focus-lost modifier release, and Touch gesture support
- VNC listening mode

## Requirements
- **Java 21** or newer
- **Apache Maven 3.9+**

## How to build, test, and simulate

### With `mise`

1. Copy `.env.local.example` to `.env.local` (git-ignored) if you want custom host/port defaults.
2. Run tasks with `mise`:

```shell
mise trust
mise run test       # Run JUnit 5 unit + RFB 3.8 loopback simulation tests
mise run sim-test   # Run only the end-to-end RFB 3.8 loopback simulation test
mise run sim        # Start a local mock RFB 3.8 server on 127.0.0.1:5900 (Security: NONE)
mise run bench      # Run JMH 1.x vs 2.x codec and pipeline benchmarks (-prof gc)
mise run run        # Build and launch the OpenJFX VNC viewer
mise run run-swing  # Launch the pure Java Swing VNC demo viewer
mise run verify     # Clean, test, and package all modules
```

### Directly with Maven

```shell
mvn clean install
```

Run the OpenJFX desktop viewer via the OpenJFX Maven plugin:

```shell
mvn -pl jfxvnc-app javafx:run
```

Or run the shaded JAR directly:

```shell
java -jar jfxvnc-app/target/jfxvnc-app-2.0.0-SNAPSHOT-shaded.jar
```

## Maven Dependencies

```xml
<!-- Core RFB/VNC protocol (no UI dependencies) -->
<dependency>
  <groupId>org.jfxvnc</groupId>
  <artifactId>jfxvnc-net</artifactId>
  <version>2.0.0-SNAPSHOT</version>
</dependency>

<!-- OpenJFX viewer components -->
<dependency>
  <groupId>org.jfxvnc</groupId>
  <artifactId>jfxvnc-ui</artifactId>
  <version>2.0.0-SNAPSHOT</version>
</dependency>

<!-- Pure Java Swing viewer components -->
<dependency>
  <groupId>org.jfxvnc</groupId>
  <artifactId>jfxvnc-swing</artifactId>
  <version>2.0.0-SNAPSHOT</version>
</dependency>
```

## License
[Apache License, Version 2.0](http://www.apache.org/licenses/LICENSE-2.0)

Trademarks:

VNC® and RFB® are registered trademarks of RealVNC Limited and are protected by trademark registrations and/or pending trademark applications in the European Union, United States of America and other jurisdictions. Java™ and JavaFX™ are registered trademarks of Oracle and/or its affiliates. Other trademarks and logos are the property of their respective owners.

This project is an unofficial piece of software and has nothing in common with the companies above.

THERE IS NO WARRANTY FOR THE PROGRAM, TO THE EXTENT PERMITTED BY APPLICABLE LAW. EXCEPT WHEN OTHERWISE STATED IN WRITING THE COPYRIGHT HOLDERS AND/OR OTHER PARTIES PROVIDE THE PROGRAM "AS IS" WITHOUT WARRANTY OF ANY KIND, EITHER EXPRESSED OR IMPLIED, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE. THE ENTIRE RISK AS TO THE QUALITY AND PERFORMANCE OF THE PROGRAM IS WITH YOU. SHOULD THE PROGRAM PROVE DEFECTIVE, YOU ASSUME THE COST OF ALL NECESSARY SERVICING, REPAIR OR CORRECTION.
