package app.hushmessenger.patches.controls

import app.hushmessenger.patches.MessengerTarget
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private val messengerRuntime = bytecodePatch {
    extendWith("extensions/messenger.mpe")
}

val liquidGlassPatch = bytecodePatch(
    name = "Ruslin Liquid Glass",
    description = "Floating Messenger tabs with live blur and refraction on Android 12 or newer.",
    default = true,
) {
    compatibleWith(MessengerTarget.COMPATIBILITY)
    dependsOn(messengerRuntime)
    execute {
        val factory = mutableClassDefBy(FACTORY_TYPE)
        val application = factory.methods.single { it.hookId() == INSTANTIATE_APPLICATION }
        validateFactory(factory.methods.single { it.hookId() == INSTANTIATE_ACTIVITY }, application)
        val exit = application.implementation!!.instructions.indexOfFirst { it.opcode == Opcode.RETURN_OBJECT }
        val app = application.getInstruction<OneRegisterInstruction>(exit).registerA
        application.addInstructions(exit,
            "invoke-static/range {v$app .. v$app}, Lapp/hushmessenger/extension/MessengerGlass;->register(Landroid/app/Application;)V")
    }
}

val ruslinMetaAiPatch = bytecodePatch(
    name = "Hide Meta AI",
    description = "Hide Meta AI tabs, entry points, search prompts, summaries and mention suggestions.",
    default = true,
) {
    compatibleWith(MessengerTarget.COMPATIBILITY)
    dependsOn(messengerRuntime)
    execute {
        for ((hook, ids) in metaAi591) for (id in ids) {
            val method = mutableClassDefBy(id.substringBefore("->")).methods.singleOrNull { it.hookId() == id }
                ?: throw PatchException("Messenger 348119572 expected for $hook, missing $id")
            when (hook) {
                TAB_CONFIG -> method.injectTabConfig()
                AI_MENTIONS -> method.injectAiMentions()
                AI_COMMANDS -> method.injectAiCommands()
                AI_SEARCH_HINT -> method.injectAiSearchHint()
                AI_SEARCH_SCREEN_HINT -> method.injectAiSearchScreenHint()
                AI_MENTION_ROWS -> method.injectAiMentionRows()
                "ai_tab", AI_MUSE_TAB -> method.injectSwitch("$SETTINGS->hideMetaAiTab()Z", "0x0")
                else -> {
                    if (hook == AI_SUMMARY) method.validateAiSummary()
                    method.injectSwitch("$SETTINGS->hideMetaAi()Z", "0x0")
                }
            }
        }
    }
}
