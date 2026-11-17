# OpenPrint UI Theme (`io.openprint.ui.theme`)

## Overview
Provides the Print Studio visual design system for Jetpack Compose screens in `io.openprint.ui`, including color/radius tokens, Material 3 theme configuration, edge-to-edge system bar setup, and custom `Canvas`-drawn geometric icons.

## Interface
- `Theme.kt`:
  - `StudioPalette` — design tokens for paper/ink surfaces (`PaperCanvas`, `SheetSurface`, `MatteWell`, `Hairline`), ink hierarchy (`InkPrimary`, `InkMuted`, `InkSubtle`), accent/status colors (`AccentPress`, `AccentPressSoft`, `AccentPressInk`, `ReadyPine`, `ReadyPineSoft`, `AlertVenetian`, `AlertVenetianSoft`), and corner radii (`CardRadius`, `ControlRadius`, `BadgeRadius`).
  - `OpenPrintTheme(content: @Composable () -> Unit)` — applies `MaterialTheme` with `StudioColorScheme`, `StudioTypography`, and `StudioShapes`.
  - `ComponentActivity.enableStudioEdgeToEdge()` — configures transparent light status and navigation bars on the host activity.
- `Icons.kt`:
  - `StudioIcons` — `@Composable` geometric `Canvas` icon functions (`Printer`, `Document`, `PhotoFrame`, `RadarScan`, `Plus`, `Sliders`, `Chevron`).

## Invariants
- `Theme.kt:OpenPrintTheme` always binds a light-only `lightColorScheme` (`StudioColorScheme`) with fixed `StudioTypography` and `StudioShapes` (`small = BadgeRadius`, `medium = ControlRadius`, `large = CardRadius`).
- `Icons.kt:StudioIcons.*` scale all stroke widths and geometry proportionally from `size.minDimension` and require an explicit `tint: Color` argument (they do not read `LocalContentColor`).
- `Theme.kt:enableStudioEdgeToEdge` always installs `SystemBarStyle.light` with `android.graphics.Color.TRANSPARENT` for both status and navigation bars.

## Side Effects
- `Theme.kt:ComponentActivity.enableStudioEdgeToEdge` mutates the host activity window's system bar and edge-to-edge display flags via `ComponentActivity.enableEdgeToEdge`.
- All palette tokens, `OpenPrintTheme`, and `StudioIcons` composables perform no disk, network, or persistent state mutations.

## Verification
- Run: `.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon --console=plain`
