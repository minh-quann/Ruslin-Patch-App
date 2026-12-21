# Shared glass appearance

Facebook and Messenger share `RegularGlassAppearance` and
`RegularGlassTransition`. Material polarity follows the host app's light/dark
answer automatically, with no separate toggle, picker or stored mode. Facebook
uses its native dark-mode controller answer. Messenger uses its native controller
answer when available, otherwise the bar's themed context (not the application
context's system mode). `HostGlassTheme` resolves the themed isLightTheme attribute
before falling back to that context's configuration.

A photo or video behind the glass does not choose another mode. These two apps
no longer draw a hidden luminance probe or perform GPU readbacks for this policy.
Old `buwin_glass_core/appearance` manual preferences are ignored. The old picker
UI and storage helper have been removed.

Ink and surface tint share a 250 ms transition. Touch pauses the transition;
a 700 ms release hold keeps color changes outside the original pill settling.
The component's shadow/reflection polarity follows the same app theme. Native
backdrop/video capture, lens effects, gesture code and spring constants remain
independent. Facebook's chosen accent is preserved.

TikTok keeps its existing AdaptiveGlassIcon implementation and byte-identical
extension payload in this update. Legacy sampling code remains available for
TikTok and is stripped from Facebook/Messenger DEX by R8.

Messenger's dedicated outline uses the native filled bitmap's canvas aspect and
visible bounds, rasterizing vector geometry once. Both content rows retain their
original behavior: any icon reached by the moving lens can become filled. The
outline alignment tests allow one pixel of raster anti-aliasing quantization.

Reference: Kyant0's original example reads the active UI theme to choose its
palette: https://github.com/Kyant0/AndroidLiquidGlass/blob/65ab177e90e5c1d8c62e70cf7755841982da65f6/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidBottomTabs.kt

## Backdrop lens for Android Views

`LiquidGlass` uses the original Kyant0 Backdrop 2.0.1 AGSL and Android RenderEffect blur to render a bitmap with refraction
and RGB dispersion on Android 13+. `LiquidGlassControls` exposes the matching
sliders and their defaults. The renderer does not acquire its own backdrop.
Ruslin Keyboard's settings preview applies the shader to the preview's own image
layer. Its input window uses WeType's compositor blur for content behind the IME.

## Bottom tabs

Facebook, Instagram and Messenger import `LiquidBottomTabs` and `LiquidBottomTab`
from this module. Each host supplies the current animated bar height in dp.
The lens, shadows, padding and touch positions use that same height and the
current measured width. Keep the gesture alive across size changes so a press
during collapse follows the selected tab without jumping.

To check a change, hold the first and last tabs at full height and after
scrolling down. Drag across the compact bar and release on a different tab.
Check that the highlight stays centered and the selected tab follows the release.
