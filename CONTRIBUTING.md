# Contributing to OpenPrint Studio

Thank you for your interest in contributing to OpenPrint Studio!

## Code Architecture & Philosophy
- **Zero Third-Party Dependencies:** OpenPrint Studio is a clean-room implementation with zero vendor binaries (`.so`) and zero third-party HTTP/imaging/document libraries. All networking, parsing, and rendering must use Android platform APIs or standard JDK libraries.
- **Layering & Separation:**
  - `io.openprint.engine`: Headless printing, scanning, and discovery. Must **never** depend on `ui` or Android `PrintService`.
  - `io.openprint.ui`: Jetpack Compose companion application.
  - `io.openprint.service`: Android system `PrintService` implementation.
- **Ponytail Rule:** Write the minimum code necessary to solve the problem completely. Avoid speculative wrappers or unused abstractions.

## Development & Verification
1. Ensure JDK 17 and Android SDK 35 are installed.
2. Run all unit tests:
   ```bash
   ./gradlew testDebugUnitTest --no-daemon --console=plain
   ```
3. Assemble and verify debug & release builds:
   ```bash
   ./gradlew assembleDebug assembleRelease --no-daemon --console=plain
   ```
4. All unit tests must pass with 0 failures before opening a pull request.
