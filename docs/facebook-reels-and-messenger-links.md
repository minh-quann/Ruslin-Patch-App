# Facebook Reels viewport and Messenger Facebook links

## Reels

The native Reels RecyclerView uses a page stride shorter than the outer ViewPager. Clearing its footer reserve and adding generic feed padding exposes the preloaded next page below the current reel. NativeReelsViewport detects the Reels list by its recycler, decoder and action rail, preserves the native footer reserve and clips the viewport to the native page area. Generic feed padding no longer applies to this list.

Only the current portrait SurfaceView/TextureView decoder is enlarged to cover the top inset. The page, list, header, captions and gestures retain their own geometry. Portrait video keeps its aspect ratio and its lower edge; landscape or large letterbox gaps are left native. Caption/action controls and the separate paused seek panel each move as a single group above the floating bar. Saved transforms, clipping and status-bar contrast/color are restored when leaving Reels. Native decoder buffers and hidden SurfaceControl APIs are not changed.

Three regression scenarios on API 35/37 check page stride and a rendered footer pixel, pause panel placement without nested offsets, stable repeated updates and restoration on leaving the tab. These are view-level tests; the newly patched APK still needs a physical-device playback/pause/scroll check, especially for Facebook's separate SurfaceView compositor.

## Messenger links — second routing repair

Reproduced on the physical Honor: the accessibility button `Ứng dụng Facebook` opened Messenger's `com.facebook.browser.lite.BrowserLiteActivity`, not the system-browser branch intercepted by the first repair. The resulting intent had data `https://m.facebook.com/` with a query and no action. On this device an ordinary VIEW/BROWSABLE resolution of that homepage returned Honor's resolver, while `fb://feed` with Facebook's package had no implicit handler. Facebook domains were approved and user link handling was allowed. Therefore domain approval alone and the old VIEW-only/default-resolver guards could not handle this flow.

The installed APK was pulled and verified to contain the first repair, ruling out an unchanged Messenger APK as the explanation for that reproduction. Facebook's enabled exported `CatchAllUriAliasActivity` could be started explicitly with the homepage using ADB. Its manifest default is enabled=false; runtime component overrides must be checked before using manifest ActivityInfo.enabled.

The repair now runs at entry to the shared browser coroutine, before either BrowserLite or the external-browser branch. It copies high parameter registers down and reuses the coroutine's existing immediate-success result only after a successful app launch. A second hook at FacebookLinksHelper#launchFb4a:1 covers the native Facebook web-link path before Meta's CrossAppLauncher eligibility checks. Failed/declined launches execute the untouched native code. Binder caller trust and MessengerSignature remain unchanged.

For Facebook HTTP(S) URLs, Messenger now prefers installed Facebook's known exported link handlers directly. It respects explicit component/application disable states, including runtime aliases enabled over a disabled manifest default. A remaining default-resolution path supports renamed Facebook packages and Lite. This is app-first routing inside Messenger: it does not require Facebook's homepage to match an implicit Android App Link filter. It does not change Android link preferences. URLs, queries and fragments are preserved. Unrelated hosts, embedded credentials and non-web actions remain native; no URL is logged. Unknown or unavailable handlers fall back to Messenger.

Regression tests include no implicit homepage handler, missing intent action, runtime alias enable/disable, non-exported handlers, immutable original intents, failed starts, spoofed hosts, and unaffected Instagram/Shopee. Tests alone do not validate the final runtime on a signed production install. CLI --validate and serialized DEX inspection check the actual stock 584.1 arm64 patch sites and success/fallback branches.

## Messenger 591.1.0.72.94 (348119572)

The curated build previously included only Liquid Glass and Hide Meta AI. Select **Open Facebook links** to include the three routing hooks independently of the legacy restore patch. The runtime needs FamilyLinks.java. Two methods contain the browser log string in this build, so match it inside MessengerBrowserLauncher. The original immediate result is `LX/WlM;->A05:LX/WlM;`.

Run the serialized check after patching the stock 591.1 arm64 APK:

```sh
javac -cp /path/to/morphe-desktop.jar -d /tmp/buwin-link-check apps/messenger/scripts/VerifyFacebookLinkHooks.java
java -cp /tmp/buwin-link-check:/path/to/morphe-desktop.jar VerifyFacebookLinkHooks /path/to/patched-messenger.apk
```

The checker verifies the runtime methods exist and all three hooks occur once, the static coroutine versus instance launcher parameter offsets, the immediate-success result, and that declines land at the original method entry.

## Foreground receiver correction

Physical investigation of the subsequent no-op found that the enabled CatchAllUriAliasActivity targets SilentAppActivity. Its onActivityCreate explicitly calls moveTaskToBack before handling the URL; starting it successfully cannot be treated as a visible Facebook launch. The router now prefers FacebookLoggedInUsersDeeplinkAliasActivity (target IntentUriHandler) and rejects aliases whose targetActivity is SilentAppActivity. ADB start of the logged-in alias with the homepage returned FbMainTabActivity (224 ms), confirming a foreground destination on this installation. Tests cover rejection of the silent alias, along with runtime enabled overrides.

The actual shared-post tap was also reproduced: ActivityManager's last launch targeted CatchAllUriAliasActivity with the post URL while Messenger remained resumed. Opening that exact URL via the logged-in alias returned Facebook ImmersiveActivity in 170 ms. The native CrossApp last-mile transformer is now hooked too: it redirects Facebook web intents to the foreground handler while preserving their extras, flags and data. This transformer does not start another activity; native launch executes once. Instagram/Shopee and unavailable Facebook destinations remain unchanged.

## Status inset for edge-to-edge Reels containers

A container screen position of y=0 does not mean that its decoder has no status-bar inset. NativeReelsViewport now reads the root WindowInsets status-bar height, using a bounded positive container offset as a fallback. Portrait decoder fill still excludes ordinary letterboxing and landscape media, retains native page stride/footer clipping, and restores its transform on leaving Reels. API 35/37 view regressions include a pager at screen y=0 with a decoder inset by 24 px, repeated updates and restoration. No phone inspection or control was performed for this follow-up; actual Facebook SurfaceView playback and appearance need verification after patching.
