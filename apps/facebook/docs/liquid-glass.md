# Facebook liquid glass

The Facebook integration uses the same embedded Kyant/Ruslin capsule and spring
lens as the TikTok patch. Enable **Liquid Glass bottom bar** in Appearance and
restart Facebook. Android 12/API 31 or newer is required. The switch is always visible at the top of Appearance (Hiển thị), even when the
bottom-tab patch status is unavailable in an extension-only updated bundle.
The switch takes priority
over the top-tab setting so the capsule appears at the bottom.

Appearance exposes two scroll options below Liquid Glass. **Keep Liquid Glass visible
while scrolling** suppresses Home's native tab-strip hiding. **Shrink Liquid Glass
while scrolling** uses Home's existing scroll-away signal to animate the capsule
between full size and 84% width / 82% height over 200ms; upward scrolling or reaching
the resting offset expands it. All tab actions remain available. Compacting changes the capsule layout bounds,
not the source scene scale: video and overlaid controls stay at their original
screen positions. Hit testing uses those same layout bounds without scaling touch
coordinates. Enabling either scroll mode turns off the other and updates its
switch. An older conflicting saved state is normalized when Appearance opens. Liquid Glass and shrinking while scrolling default on; keeping the bar visible defaults off. Explicit saved choices remain effective. Changes require restarting Facebook. Native
bar transitions off the Home feed are preserved, and disabling/pausing glass leaves
Facebook's original scroll behavior in control.

Blur is 1.2dp. The bar’s background lens uses 14dp refraction (previously 21dp). The light/dark surface tints are 18%/22%, so content remains
visible through the capsule. The backdrop also observes native content invalidation,
including images arriving after the initial 350ms settling window. Native subtree
recording compensates the source View’s own scroll, so the selected Facebook page
is sampled rather than page zero when the ViewPager has scrolled horizontally. It ignores
Compose and window/system-bar decoration so it does not trigger its own capture loop.

The bar reserves 80dp: a 56dp capsule, 8dp above, and 16dp below, with 16dp side
margins. Facebook resets the native row to 56dp on tab changes; the host restores
its 80dp layout parameter whenever the row is laid out, preventing the capsule
from being compressed to 32dp after its vertical margins. Native tabs retain their navigation listeners and accessibility metadata.
The startup scanner retries every frame until the native tab row exists; a laid-out
row mounts synchronously before drawing, so its original flat strip does not appear
for a posted frame or the old one-second scan delay.
The mirror is a decoration in the tab bar’s own overlay, so it never changes
the list of native tabs or participates in their measurement. Facebook’s custom
tab glyph is read from its own Drawable rather than assuming an ImageView. It follows native selected artwork, hides text labels, and displays numeric
notification badges. Hidden native tabs are omitted and changes rebuild the mirror.

Only gestures beginning inside the visible capsule are captured. Sliding moves the
lens; releasing selects a tab. Cancellation and multitouch return the lens to its
native selection. Each gesture keeps its own receiver reference, so finishing one
cannot unregister the host. Removing a host restores the Window callback after any
held gesture finishes.

Container backgrounds, foregrounds, clipping, height and selection-line Paint alpha
are saved and restored when disabled, paused or detached. Icon/badge Drawable fields,
Paths and unrelated ancestor Paint fields are never erased. Compose is excluded from
the separate see-through-bar traversal. Liquid glass alone does not frost the top bar.

The backdrop records native custom containers as intact subtrees, including their
own drawing. SurfaceView subtrees are traversed without redrawing the surface, so
capture cannot move a video surface. Video overlapping the capsule is sampled with
asynchronous PixelCopy, with one request in flight. Facebook 584's `X.7v2` inherits
the public `getSurface()` API from `X.l6p`: it returns the decoder producer held by
a WeakReference, falling back to the Android holder only when no decoder exists.
The producer must be preferred over `holder.surface`, which can be an empty BLAST
layer. On the Honor phone, SurfaceFlinger showed a separate 720x1280 decoder beneath
a 1320x2347 display view. Holder coordinates must not crop that decoder buffer.
Separate producers use a full-source thumbnail bounded to 384x768, replayed into
the source View's bounds and clipped by the backdrop region. Ordinary holder
surfaces retain region-only PixelCopy. No window screenshot is taken by the renderer.
Live video sampling follows display pulses rather than the previous 180ms
SurfaceView / 120ms TextureView timer. A successful copy wakes the next display
pulse immediately; only three consecutive copy failures enable a 500ms retry delay.

The main ViewPager's native bottom padding is removed while glass is active.
The reserve is transferred to the top-level scrolling content with clipping to
padding disabled, so posts can draw behind the floating capsule and the last row
can still scroll clear of it. Pager/list padding is restored when glass releases.
Full-screen Reels has a separate lower overlay containing the right action rail,
author and caption. Its screen-space bottom is raised above the glass host with an
8dp gap; the video and top controls keep their native positions. Translation is
recomputed from native coordinates, restored on tab changes and when glass releases,
and never accumulates over frames. Detection uses the video/overlay hierarchy and
action-rail geometry rather than version-specific obfuscated resource IDs.
Reels can also reserve a second footer inside its tab page, exposing a rectangular
window-colored strip around the capsule. Matching bottom margins, parent padding
or fixed-height reserves are removed so the page continues behind the floating bar,
and restored when glass releases. Native footer holders and decorative siblings
are rediscovered during layout because Facebook can introduce them after mounting
the glass host. Decorative siblings are hidden as complete views, including custom
drawing and children; all native alpha/background state is restored on release.
Facebook's private foreground implementation and decorative separator are handled
without deleting tab artwork. Window registration also supports tabs whose Context
is application-scoped, so native long-press handlers never receive a glass gesture.

## Local build and checks

```sh
python3 scripts/build-local-extension.py --android-platform android-37.0
python3 scripts/test-local-glass.py --skip-build
```

The builder compiles all extension Java/Kotlin sources and runs R8 to produce one
`extensions/facebook/build/local-extension/classes.dex`. It also retains the exact
pre-R8 `extension.jar` for the JVM tests. Compose and its libraries use a private
`GlassFunction1` interface before R8, while Java callbacks (ReelDownload, CommentGif
and DefaultCommentOrder) keep Facebook’s public `kotlin.jvm.functions.Function1`
as a library dependency. Facebook’s interface has an obfuscated marker superclass;
sharing it with Compose breaks Kotlin arity checks, while relocating the Java
callbacks causes Reels to crash with IncompatibleClassChangeError. The builder
checks the shipped DEX for this boundary before updating any bundle. The offline test runner uses cached
Robolectric/Compose dependencies and Android runtimes; it does not require the
Morphe Gradle plugin. Tests cover API 30 fallback, API 35 and API 37, backdrop custom
drawing/surface exclusion, repeated gestures, callback restoration, native chrome
restoration, host detach, hidden tabs and cancellation of queued mounts.

To update a local Morphe bundle, pass `--cache /path/to/bundle.mpp` to the builder.
It backs up the bundle and replaces both `extensions/facebook.mpe` and
`extensions/shared.mpe`, checking all other entries and verifying replacement bytes.
The patcher loads shared.mpe first: its shared classes win over duplicate classes
in Facebook. Updating only facebook.mpe leaves the runtime translation table stale.
The builder emits a separate shared.dex from the compiled shared-library classes
and refuses bundle updates without it. Facebook treats the shared classes as
library dependencies during R8, so the two shipped DEX payloads have no duplicate
class definitions or conflicting synthetic lambda classes. Use the bundle that Morphe actually selects.
The local glass extension is packaged in the v0.18.0 MPP. Morphe's upstream
v0.18.1 cache is separate and does not automatically acquire these local edits.
Build the Facebook APK through Morphe again to use the updated extension.

The follow-up was checked on emulator-5554, Android 17/API 37: all six icons render,
the opaque footer is gone, and a long slide changes the selected tab without opening
the native tab-customization sheet. The updated APK was installed over the existing
app with the same signing certificate and without clearing application data. No
physical-phone visual result is implied.
