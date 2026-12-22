/*
 * Copyright 2026 Ruslin contributors
 * https://github.com/minh-quann/buwin-tiktok-patches
 */
package app.morphe.patches.tiktok.interaction.videooverlays

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val NATIVE_BOTTOM_BAR = "Lapp/morphe/extension/tiktok/feed/NativeBottomBar;"
private const val BOTTOM_ASSEM = "Lcom/ss/android/ugc/aweme/main/assems/mainfragment/BottomTabAssemBase;"
private val mainInflaters = listOf(
    "Lcom/by/andInflater/homepage_common_fragment_main_page;",
    "Lcom/by/andInflater/homepage_common_fragment_main_page_opt;",
)

/**
 * Discover the ORIGINAL bottom component through the controller's resource and both native
 * inflaters, rather than pinning an obfuscated class (05pn on 47.4.3). It must be the same
 * LinearLayout subclass in both inflaters and must still inherit these two methods unchanged.
 */
internal fun BytecodePatchContext.installNativeGlassBar() {
    val getter = classDefBy(BOTTOM_ASSEM).methods.single {
        it.parameterTypes.isEmpty() && it.returnType == "Landroid/view/ViewGroup;"
    }
    val ids = getter.implementation!!.instructions.filterIsInstance<NarrowLiteralInstruction>()
        .map { it.narrowLiteral }.filter { (it ushr 24) == 0x7f }.distinct()
    check(ids.size == 1) { "Native bottom bar: controller no longer identifies one bottom-tabs resource" }
    val barId = ids.single()
    val owners = mainInflaters.map { inflater ->
        val factories = classDefBy(inflater).methods.filter { method ->
            method.implementation?.instructions?.any {
                (it as? NarrowLiteralInstruction)?.narrowLiteral == barId
            } == true
        }
        check(factories.size == 1) { "Native bottom bar: $inflater has no unique bottom-tabs factory" }
        val code = factories.single().implementation!!.instructions.toList()
        val sites = code.indices.filter { (code[it] as? NarrowLiteralInstruction)?.narrowLiteral == barId }
        check(sites.size == 1) { "Native bottom bar: bottom-tabs resource is ambiguous in $inflater" }
        val index = sites.single()
        val allocation = (maxOf(0, index - 6) until index).lastOrNull { code[it].opcode == Opcode.NEW_INSTANCE }
        check(allocation != null) { "Native bottom bar: no component allocation before its resource" }
        checkNotNull(code[allocation].getReference<TypeReference>()).type
    }.distinct()
    check(owners.size == 1) { "Native bottom bar: the native inflaters disagree about the component" }
    val owner = owners.single()
    val component = classDefBy(owner)
    val parent = checkNotNull(component.superclass)
    check(classDefBy(parent).superclass == "Landroid/widget/LinearLayout;") {
        "Native bottom bar: component no longer extends the expected LinearLayout base"
    }
    check(component.methods.none { it.name in setOf("onMeasure", "dispatchDraw", "onApplyWindowInsets", "onAttachedToWindow", "onDetachedFromWindow", "onPreDraw") }) {
        "Native bottom bar: component already implements measurement/drawing; review its new behavior"
    }
    val measure = nativeOverride(owner, "onMeasure", listOf("I", "I"), 4, """
        invoke-static { p0, p2 }, $NATIVE_BOTTOM_BAR->heightSpec(Landroid/view/View;I)I
        move-result p2
        invoke-super { p0, p1, p2 }, $parent->onMeasure(II)V
        return-void
    """)
    val draw = nativeOverride(owner, "dispatchDraw", listOf("Landroid/graphics/Canvas;"), 2, """
        invoke-static { p0, p1 }, $NATIVE_BOTTOM_BAR->drawBackground(Landroid/view/View;Landroid/graphics/Canvas;)V
        invoke-super { p0, p1 }, $parent->dispatchDraw(Landroid/graphics/Canvas;)V
        return-void
    """)
    check(component.methods.none { it.name == "dispatchTouchEvent" })
    val touch = nativeOverride(owner, "dispatchTouchEvent", listOf("Landroid/view/MotionEvent;"), 3, """
        invoke-static { p0, p1 }, Lapp/morphe/extension/tiktok/feed/NativeGlassBar;->consumeTouch(Landroid/view/View;Landroid/view/MotionEvent;)Z
        move-result v0
        if-eqz v0, :native_tab_touch
        return v0
        :native_tab_touch
        invoke-super { p0, p1 }, $parent->dispatchTouchEvent(Landroid/view/MotionEvent;)Z
        move-result v0
        return v0
    """, "Z", AccessFlags.PUBLIC.value)
    check(component.methods.none { it.name == "getChildCount" })
    val childCount = nativeOverride(owner, "getChildCount", emptyList(), 2, """
        invoke-super { p0 }, $parent->getChildCount()I
        move-result v0
        invoke-static { p0, v0 }, Lapp/morphe/extension/tiktok/feed/NativeGlassBar;->nativeChildCount(Landroid/view/ViewGroup;I)I
        move-result v0
        return v0
    """, "I", AccessFlags.PUBLIC.value)
    val detach = nativeOverride(owner, "onDetachedFromWindow", emptyList(), 1, """
        invoke-static { p0 }, Lapp/morphe/extension/tiktok/feed/NativeGlassBar;->release(Landroid/view/View;)V
        invoke-super { p0 }, $parent->onDetachedFromWindow()V
        return-void
    """)
    val mask = "Lcom/ss/android/ugc/aweme/feed/ui/seekbar/VideoSeekBarMaskView;"
    val maskDefinition = classDefBy(mask)
    // Widen only the vertical tolerance of the native seek gesture. TikTok still
    // decides whether the video is seekable and handles vertical feed swipes.
    mutableClassDefBy(mask).methods.single { it.name == "onInterceptTouchEvent" }.apply {
        val code = implementation!!.instructions
        val setting = code.indexOfFirst {
            it.getReference<StringReference>()?.string == "increase_seek_bar_touch_area"
        }
        if (setting >= 0) {
            val index = (setting + 1 until minOf(setting + 16, code.size)).singleOrNull {
                code[it].opcode == Opcode.CONST_16 &&
                    (code[it] as NarrowLiteralInstruction).narrowLiteral == 12
            }
            if (index != null) {
                val register = (code[index] as OneRegisterInstruction).registerA
                replaceInstruction(index, "const/16 v$register, 0x12")
            }
        }
    }
    val maskParent = checkNotNull(maskDefinition.superclass)
    check(maskDefinition.methods.none { it.name == "onMeasure" && it.parameterTypes == listOf("I", "I") })
    mutableClassDefBy(mask).methods.add(nativeOverride(mask, "onMeasure", listOf("I", "I"), 3, """
        invoke-static { p0 }, $NATIVE_BOTTOM_BAR->measureFeed(Landroid/view/ViewGroup;)V
        invoke-super { p0, p1, p2 }, $maskParent->onMeasure(II)V
        return-void
    """))
    val target = mutableClassDefBy(owner)
    listOf(measure, draw, touch, childCount, detach).forEach { target.methods.add(it) }
}

private fun nativeOverride(owner: String, name: String, parameters: List<String>, registers: Int,
                           code: String, result: String = "V",
                           flags: Int = AccessFlags.PROTECTED.value): MutableMethod = MutableMethod(ImmutableMethod(owner, name,
    parameters.map { ImmutableMethodParameter(it, null, null) }, result, flags,
    null, null, ImmutableMethodImplementation(registers, emptyList(), null, null))).also { it.addInstructions(code) }
