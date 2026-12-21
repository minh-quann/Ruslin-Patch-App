/* Copyright 2026 Ruslin contributors. */
package app.morphe.patches.instagram.misc.resignedtrust

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.string
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference

internal object FacebookSsoResolverFingerprint : Fingerprint(
    returnType = "Lcom/facebook/fblibraries/fblogin/FirstPartySsoSessionInfo;",
    // Fingerprint filters are ordered: the signature check precedes both provider literals.
    filters = listOf(string("UnifiedSsoLoginUtil"),
        methodCall(definingClass = "Landroid/content/pm/PackageManager;", name = "checkSignatures"),
        string("UserValuesProvider"), string("FirstPartyUserValuesProvider")),
)

internal object FacebookStartupSsoFingerprint : Fingerprint(
    filters = listOf(string("InstagramSsoLoginUtil"),
        string("Exception occurred while resolving sso session from %s")),
)

/** Supply the real Application context before native provider identity construction caches it. */
internal fun MutableMethod.prepareFacebookStartupSso() {
    if (!AccessFlags.STATIC.isSet(accessFlags) ||
        parameterTypes.size != 2 || parameterTypes[0].toString() != "Landroid/content/Context;" ||
        !parameterTypes[1].startsWith("L") || !returnType.startsWith("L"))
        throw PatchException("Restore trust: native startup SSO arguments changed")
    addInstruction(0, "invoke-static/range { p0 .. p0 }, Lapp/hushgram/extension/instagram/misc/InstagramSignature;->prepareFacebookSso(Landroid/content/Context;)V")
}

/** Change only the native same-key branch; keep native first-party validation and session handling. */
internal fun MutableMethod.routeFacebookSsoProvider() {
    val parameters = parameterTypes.map(CharSequence::toString)
    if (!AccessFlags.STATIC.isSet(accessFlags) || parameters.size != 3 ||
        parameters[0] != "Landroid/content/Context;" || !parameters[1].startsWith("L") ||
        parameters[2] != "Ljava/lang/String;")
        throw PatchException("Restore trust: Facebook SSO resolver arguments changed")
    val matches = implementation!!.instructions.withIndex().filter { (_, instruction) ->
        instruction.opcode in setOf(Opcode.CONST_STRING, Opcode.CONST_STRING_JUMBO) &&
            ((instruction as? ReferenceInstruction)?.reference as? StringReference)?.string == "UserValuesProvider"
    }
    if (matches.size != 1) throw PatchException("Restore trust: expected one same-key SSO provider branch")
    val (index, instruction) = matches.single()
    val result = (instruction as OneRegisterInstruction).registerA
    replaceInstruction(index, "invoke-static/range { p0 .. p2 }, Lapp/hushgram/extension/instagram/misc/InstagramSignature;->facebookSsoProvider(Landroid/content/Context;Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/String;")
    addInstruction(index + 1, "move-result-object v$result")
}
