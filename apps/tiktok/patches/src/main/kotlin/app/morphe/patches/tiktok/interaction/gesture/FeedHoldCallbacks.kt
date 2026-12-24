/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.patches.tiktok.interaction.gesture

import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod

// Shared by playback speed and the optional gesture patch without registering the latter.
internal fun BytecodePatchContext.coordinateLongPressCallbacks(): List<MutableMethod> {
    val matches = CoordinateLongPressCallbackFingerprint.matchAllOrNull().orEmpty()
    if (matches.size != 2) {
        throw PatchException(
            "Long-press controls: expected two feed coordinate listeners holding a " +
                "BaseFeedPageParams and one (float, float) callback, found ${matches.size}.",
        )
    }
    val shared = matches[0].originalClassDef.interfaces.toSet() intersect matches[1].originalClassDef.interfaces.toSet()
    val declaresCallback = shared.singleOrNull()?.let { type ->
        classDefByOrNull(type)?.methods?.singleOrNull { method ->
            method.returnType == "V" &&
                method.parameterTypes.map(CharSequence::toString) == listOf("F", "F")
        }
    } != null
    if (!declaresCallback) {
        throw PatchException(
            "Long-press controls: the two feed coordinate listeners no longer share one " +
                "interface declaring the (float, float) callback; they share $shared.",
        )
    }
    return matches.map { it.method }
}
