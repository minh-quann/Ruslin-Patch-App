# Instagram Liquid Glass

Instagram now uses the Facebook Compose/Kyant renderer on Android 12+ when Glass tab bar
and Liquid glass look are enabled (both default on for a new configuration). It uses the
same capsule, spring selection, backdrop refraction and adaptive icon contrast as Facebook.
It mirrors Instagram's real glyphs and badge counts and calls the original native tab actions.
Instagram's own bar children, selection, accessibility, feed/Reels layout and sheet insets remain
owned by the existing HushGram bridge. No Compose child is added to Instagram's tab list.

In Ruslin settings → Feed → **Thanh Liquid Glass khi cuộn**:

- **Thu nhỏ (mặc định)** / SHRINK: shrink the capsule and its icons on downward list scrolling.
  Every tab stays available. Scroll upward, reach the top, change tabs or touch the row to restore.
- **Ẩn khi cuộn** / HIDE: slide the row offscreen on downward list scrolling; the same restore guards apply.
- **Giữ nguyên** / KEEP: leave the list bar full size.

The new enum is mutually exclusive and takes precedence over the old hide/keep-size keys,
which remain recognized by configuration backup for compatibility. Restart Instagram after
changing the mode. Reels retain the separate inactivity-hide preference. Fullscreen viewers
are excluded from list shrink/hide. Android 11 and earlier retain the upstream Java glass path.
The legacy Search-circle layout is replaced by one Facebook-style capsule on Android 12+.

Opacity, blur on/off and strength, height, floating content, lift, haptics and haptic style
remain wired into the renderer/bridge. Rounded corners are fixed to a capsule in liquid mode.
Pausing or disabling liquid mode releases the overlay and restores native icon alpha.

## Local build and verification

```sh
python3 apps/instagram/scripts/build-local-extension.py --android-platform android-37.0
python3 apps/instagram/scripts/test-local-glass.py --skip-build
python3 scripts/build.py  # full five-app build
```

For an Instagram-only change, `scripts/update-instagram-bundle.py --base <previous.mpp>
--output <new.mpp>` replaces the two compiled Instagram DEX payloads and records current
source identity, notices and commit. It verifies byte equality for patch classes and every
other app's runtime payload. The base source commit must be the current commit or its parent.

The offline regression runner uses cached API 35 for upstream scroll tests, and adapts their
fixed bar-touch coordinates to the actual decor offset. Production source and upstream test
assertions are unchanged by that fixture adaptation. Native host tests cover detach, disabled
mode, hidden tabs, native click forwarding, immediate compact/restore and API 30 fallback.
JVM/DEX checks do not establish appearance or performance on a physical Instagram session.
