/*
 * Forked from:
 * https://gitlab.com/ReVanced/revanced-patches/-/blob/main/patches/src/main/kotlin/app/revanced/patches/tiktok/feedfilter/FeedFilterPatch.kt
 */
package app.morphe.patches.tiktok.feedfilter

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.MainActivityOnCreateFingerprint
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.navigation.MainNewIntentFingerprint
import app.morphe.patches.tiktok.misc.navigation.writes
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patches.tiktok.misc.theme.declaredVersions
import app.morphe.patches.tiktok.privacy.invokeSitesOf
import app.morphe.patches.tiktok.shared.callThroughLocals
import app.morphe.patches.tiktok.shared.guardAtEntry
import app.morphe.patches.tiktok.shared.objectIn
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.findInstructionIndicesReversedOrThrow
import app.morphe.util.findMutableMethodOf
import app.morphe.util.getFreeRegisterProvider
import app.morphe.util.getReference
import app.morphe.util.implementationOrPatchException
import app.morphe.util.indexOfFirstInstructionOrThrow
import app.morphe.util.numberOfParameterRegisters
import app.morphe.util.singleOrPatchException
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction10t
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction11x
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction3rc
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference

private const val EXTENSION_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/feedfilter/FeedItemsFilter;"
private const val PROFILE_DETAIL_PANEL_DESCRIPTOR =
    "Lcom/ss/android/ugc/aweme/detail/panel/ProfileDetailFragmentPanel;"
private const val FOLLOWING_LATEST_FIRST_CLASS_DESCRIPTOR =
    "Lapp/morphe/extension/tiktok/feedfilter/FollowingLatestFirst;"
private const val TAKO_AI_FILTER_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/feedfilter/TakoAiFilter;"
private const val AI_CAST_FILTER_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/feedfilter/AiCastFilter;"
private const val CARD_FILTERS_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/feedfilter/CardFilters;"
private const val SEARCH_LYNX_CARDS_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/feedfilter/SearchLynxCards;"
private const val LIVE_FEED_FILTER_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/feedfilter/LiveFeedFilter;"
private const val FEED_ITEM_LIST_DESCRIPTOR = "Lcom/ss/android/ugc/aweme/feed/model/FeedItemList;"
private const val FOLLOW_FEED_LIST_DESCRIPTOR = "Lcom/ss/android/ugc/aweme/follow/presenter/FollowFeedList;"
private const val FILTERED_COUNT_PILL_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/feedfilter/FilteredCountPill;"
private const val LINKED_VIDEO_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/feedfilter/LinkedVideo;"

@Suppress("unused")
val feedFilterPatch = bytecodePatch(
    name = "Hide feed ads",
    description = "Chặn quảng cáo trên bảng tin và giữa các tập phim.",
    default = true,
) {
    category("Feed")
    dependsOn(settingsPatch, 
        sharedExtensionPatch,
    )

    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        // Enables the feed filter extension after settings were loaded.
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableFeedFilter()V",
        )

        MainFeedResponseFingerprint.method.let { method ->
            val returnIndices =
                method.implementation!!.instructions.withIndex()
                    .filter { it.value.opcode == Opcode.RETURN_OBJECT }
                    .map { it.index }
                    .toList()

            returnIndices.asReversed().forEach { returnIndex ->
                val register = (method.implementation!!.instructions[returnIndex] as OneRegisterInstruction).registerA

                method.addInstructionsAtControlFlowLabel(
                    returnIndex,
                    "invoke-static/range { v$register .. v$register }, $EXTENSION_CLASS_DESCRIPTOR->filter(Lcom/ss/android/ugc/aweme/feed/model/FeedItemList;)V",
                )
            }
        }

        // The cold-start TopView is the one community leak route no list filter reaches. The
        // feed fetch hands the response's preload ads to the splash ad service before
        // fetchFeedList returns, which is where filter(FeedItemList) runs, so upstream PR #166's
        // reset of preloadAds at filter time reached nothing on 47.0.3. The list is rerouted
        // through the extension on its way into the service: with Remove ads on the service gets
        // an empty list, and the route is counted on a TopViewPreload line either way. The
        // install marker at entry puts the family in the export on a cold start that was served
        // no TopView, the way the mid-roll marker does. The marker goes in first, so the handoff
        // index below is read from the shifted body.
        FeedApiFetchFingerprint.method.apply {
            addInstruction(0, "invoke-static {}, $EXTENSION_CLASS_DESCRIPTOR->topViewPreloadInstalled()V")
            // One hook, at the read of preloadAds, which every non-null response reaches and
            // which comes before TikTok's own "nothing to preload" check. The list is counted
            // and, with Remove ads on, replaced by an empty one right there, so that check then
            // takes TikTok down the path it takes on every fetch served no ads: past the
            // stamping loop, the handoff and the preload task. Emptying at the handoff instead
            // would have handed the service an empty list it never sees in stock TikTok and run
            // its task on the result, a path nothing had ever executed. The emptied list is also
            // written back into the field, so the later readers of preloadAds (the list's clone,
            // the commerce preload) see it too. The field keeps its name and is read once; the
            // handoff is still required of the fetch so the thin request beside it cannot match.
            val (readIndex, read) = implementationOrPatchException("Feed filter").instructions.withIndex()
                .filter { it.value.isTopViewPreloadRead() }
                .singleOrPatchException("Feed filter: the feed fetch's one read of preloadAds")
            val listRegister = (read as TwoRegisterInstruction).registerA
            val holderRegister = read.registerB
            // The write-back is an iput-object, whose registers are four bits wide.
            if (listRegister > 15 || holderRegister > 15) {
                throw PatchException(
                    "Feed filter: preloadAds is read into v$listRegister from v$holderRegister, past what " +
                        "the write-back can name.",
                )
            }
            addInstructions(
                readIndex + 1,
                """
                    invoke-static/range {v$listRegister .. v$listRegister}, $EXTENSION_CLASS_DESCRIPTOR->dropTopViewPreload(Ljava/util/List;)Ljava/util/List;
                    move-result-object v$listRegister
                    iput-object v$listRegister, v$holderRegister, $FEED_ITEM_LIST_DESCRIPTOR->preloadAds:Ljava/util/List;
                """,
            )
        }

        // Some 47.0.3 main-feed lists are restored or filled after fetchFeedList has returned.
        // Every consumer still crosses this real-named getter. The extension wrapper catches
        // every Throwable and leaves the original list alone on failure, so this late safety
        // net cannot break TikTok's model read.
        FeedItemListGetItemsFingerprint.method.addInstruction(
            0,
            "invoke-static/range {p0 .. p0}, " +
                "$EXTENSION_CLASS_DESCRIPTOR->filterOnRead(Lcom/ss/android/ugc/aweme/feed/model/FeedItemList;)V",
        )

        SearchResultRequestIdFingerprint.method.apply {
            addInstructions(0, """
                iget-object v0, p0, $definingClass->mItems:Ljava/util/List;
                invoke-static {v0}, $AD_ROUTES->filter(Ljava/util/List;)Ljava/util/List;
                move-result-object v0
                iput-object v0, p0, $definingClass->mItems:Ljava/util/List;
            """)
        }
        InsertedFeedItemsFingerprint.method.addInstructions(0, """
            invoke-static/range {p3 .. p3}, $AD_ROUTES->filter(Ljava/util/List;)Ljava/util/List;
            move-result-object p3
        """)
        ProfileDetailAdEventFingerprint.method.filterProfileDetailAdEvent()
        // HushFeed 49eaa978: release only the countdown decision, preserving native bookkeeping.
        DramaBlockingAdFingerprint.method.apply {
            // Every return, not the first one. This fingerprint does not even name its method,
            // so a build that answers false down one path and true down another would have had
            // only one of them filtered, silently.
            findInstructionIndicesReversedOrThrow { opcode == Opcode.RETURN }.forEach { dramaReturnIndex ->
                val dramaRegister = getInstruction<OneRegisterInstruction>(dramaReturnIndex).registerA
                addInstructionsAtControlFlowLabel(
                    dramaReturnIndex,
                    """
                        invoke-static/range {v$dramaRegister .. v$dramaRegister}, $CARD_FILTERS_CLASS_DESCRIPTOR->shouldBlockForDramaAd(Z)Z
                        move-result v$dramaRegister
                    """,
                )
            }
        }

        // The series player's own ad slot, which Remove feed ads never reached because the ad
        // comes from a request of its own and not from the feed list (#286).
        SeriesRealtimeAdValidFingerprint.method.guardAtEntry(
            "Feed filter",
            "invoke-static {}, $CARD_FILTERS_CLASS_DESCRIPTOR->shouldRefuseSeriesRealtimeAd()Z",
            """
                const/4 v0, 0x0
                return v0
            """,
        )
        // The drama tab's own feed answer, which its requests build without FeedItemList (#294).
        SeriesFeedRespConstructorFingerprint.method.filterDramaFeedOnConstruct()
        MidAdReplaceFingerprint.method.skipAds("return-void")
        ProfileAdEligibilityFingerprint.method.skipAds("const/4 v0, 0x0\nreturn v0")
        // The detail pager and the standard feed decide independently whether to
        // allocate a Tako slot. Suppress both before the right rail is measured.
        val tako = "Lcom/ss/android/ugc/aweme/feed/assem/tikbot/"
        val model = "Lcom/ss/android/ugc/aweme/feed/model/"
        for (owner in listOf("TakoTrigger", "TakoAssem")) {
            val methods = mutableClassDefBy("$tako$owner;").methods
            val inputs = if (owner == "TakoTrigger") listOf("BaseFeedPageParams", "VideoItemParams")
                else listOf("VideoItemParams")
            for (input in inputs) {
                methods.single {
                    it.returnType == "Z" && it.parameterTypes == listOf("$model$input;")
                }.addInstructions(0, "const/4 v0, 0x0\nreturn v0")
            }
        }
        TakoAiFeedButtonBindFingerprint.method.addInstruction(
            0, "invoke-static/range {p1 .. p1}, " +
                "Lapp/morphe/extension/tiktok/feedfilter/TakoFeedSlot;->bind(Landroid/view/View;)V",
        )
        TakoAiFeedButtonSetVisibleFingerprint.method.addInstruction(0, "const/4 p1, 0x0")

    }
}

/**
 * Hands every FollowFeedList the Following loader returns to the extension's filter.
 *
 * The call can't go in front of the return instruction. On 47.6.3 the loader's `return-object v8`
 * is the last instruction of a try block whose handler is the null return (`return-object v28`),
 * and the verifier hands a handler the register state of every instruction in its try range that
 * can throw. A return can't throw, so the clean handler only ever sees v28 as null. A filter call
 * in front of that return can, and the branch into the return from the empty-list check carries
 * a List in v28 (the read list handed to the request), so Android 16 typed v28 as List at the
 * handler and rejected the whole class ("register v28 has type java.util.List but expected
 * FollowFeedList"), so the class throws a VerifyError whenever that loader runs (47.6.3 register
 * check, 2026-11-01).
 *
 * So each `return-object vN` becomes a goto to one trailing block per register, added after the
 * last instruction and so past every try range, that calls the filter on vN and returns it. The
 * goto takes the return's place, which keeps every label (branch targets, catch handlers, try
 * ends) and every address where it was, and the block verifies wherever the return did, since
 * both need vN assignable to FollowFeedList. A null return calls the filter with null, which
 * does nothing.
 */
internal fun MutableMethod.filterFollowFeedReturns() {
    val code = implementation
        ?: throw PatchException("Follow feed filter: $definingClass->$name has no implementation")
    val returns = code.instructions.withIndex()
        .filter { it.value.opcode == Opcode.RETURN_OBJECT }
        .map { it.index to (it.value as OneRegisterInstruction).registerA }
    if (returns.isEmpty()) {
        throw PatchException("Follow feed filter: $definingClass->$name never returns an object")
    }

    val filter = ImmutableMethodReference(
        EXTENSION_CLASS_DESCRIPTOR,
        "filter",
        listOf(FOLLOW_FEED_LIST_DESCRIPTOR),
        "V",
    )
    val blocks = returns.map { it.second }.distinct().associateWith { register ->
        val blockIndex = code.instructions.size
        code.addInstruction(BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, register, 1, filter))
        code.addInstruction(BuilderInstruction11x(Opcode.RETURN_OBJECT, register))
        blockIndex
    }
    returns.forEach { (index, register) ->
        val block = code.newLabelForIndex(blocks.getValue(register))
        code.replaceInstruction(index, BuilderInstruction10t(Opcode.GOTO, block))
    }
}

/**
 * Latest first on Following (#226): TikTok writes the Following request's count as the literal 20
 * in the helper that calls the API. Right before each call (the POST, and the GET on builds that
 * still have one; 47.7.3 dropped it) the extension may swap in a larger count for the first read
 * of a list, so the posts that decide slot 0 arrive together. The count is the fourth argument
 * after the receiver: the follow request index, the cursor (a long), the level, then the count, so
 * the cursor through the count are four consecutive registers of the range call and the hook can
 * take them as one range.
 */
internal fun MutableMethod.raiseFollowFeedFirstReadCount() {
    val instructions = implementationOrPatchException("Following first read").instructions.toList()
    val calls = instructions.withIndex().filter { (_, instruction) ->
        instruction.getReference<MethodReference>()?.let {
            it.definingClass == "Lcom/ss/android/ugc/aweme/follow/api/FollowFeedApiV2;" &&
                (it.name == "followFeedGet" || it.name == "followFeedPost")
        } == true
    }
    val names = calls.map { (_, call) -> call.getReference<MethodReference>()!!.name }
    if (names.count { it == "followFeedPost" } != 1 || names.count { it == "followFeedGet" } > 1) {
        throw PatchException("Following first read: Following API calls $names, expected one POST and at most one GET")
    }
    calls.asReversed().forEach { (index, call) ->
        val range = call as? RegisterRangeInstruction
            ?: throw PatchException("Following first read: the API call is not a range call")
        val cursor = range.startRegister + 2
        val count = range.startRegister + 5
        val literal = instructions.subList(0, index).lastOrNull {
            it is OneRegisterInstruction && it.registerA == count
        }
        if (literal !is NarrowLiteralInstruction || literal.narrowLiteral != 20) {
            throw PatchException("Following first read: the count v$count is not the literal 20")
        }
        addInstructions(
            index,
            """
                invoke-static/range { v$cursor .. v$count }, ${FOLLOWING_LATEST_FIRST_CLASS_DESCRIPTOR}->requestCount(JII)I
                move-result v$count
            """,
        )
    }
}

/**
 * Latest first on Following (#226): on a cold start TikTok restores the Following list it saved
 * last run and shows that list's first post as the first video, then loads the fresh list under
 * it, so the saved post played first and the newest posts were sorted below it. While the switch
 * is on the extension answers true and the hook hands the restore a null cache, which is the path
 * TikTok takes when nothing was saved: it logs "no_cache" and the fresh read fills the feed.
 */
internal fun MutableMethod.skipSavedFollowingFirstVideo() {
    requireLocals("Following saved first video", 1)
    if (parameterTypes.firstOrNull()?.toString() != FOLLOWING_CACHE_DESCRIPTOR) {
        throw PatchException("Following saved first video: $name does not take the saved cache first")
    }
    addInstructionsWithLabels(
        0,
        """
            invoke-static {}, $FOLLOWING_LATEST_FIRST_CLASS_DESCRIPTOR->skipSavedFirstVideo()Z
            move-result v0
            if-eqz v0, :morphe_keep_saved_following
            const/4 v0, 0x0
            move-object/from16 p1, v0
        """,
        ExternalLabel("morphe_keep_saved_following", getInstruction(0)),
    )
}

/**
 * Latest first on Following (#226): the server sends about 3 posts a Following read whatever count
 * is asked, and the pager asks for the next read only with 3 left below the reader, so a newer post
 * often turned up after the reader had passed older ones. Past its settings and smart load-more
 * paths, checkLoadMore compares the reader's position with the item count less a threshold from a
 * static int getter of its own class (3). The hook hands that threshold to the extension, which
 * raises it on Following while the switch is on. Straight line: this runs on every swipe of every
 * feed (#264).
 */
internal fun MutableMethod.loadFollowingFurtherAhead() {
    val instructions = implementationOrPatchException("Following load ahead").instructions.toList()
    val getters = instructions.withIndex().filter { (_, instruction) ->
        instruction.opcode == Opcode.INVOKE_STATIC &&
            instruction.getReference<MethodReference>()?.let {
                it.definingClass == definingClass && it.returnType == "I" && it.parameterTypes.isEmpty()
            } == true
    }
    val index = getters.singleOrNull()?.index
        ?: throw PatchException("Following load ahead: $name calls ${getters.size} int getters of its class, expected one")
    val result = instructions.getOrNull(index + 1)
    val subtract = instructions.getOrNull(index + 2) as? TwoRegisterInstruction
    val threshold = (result as? OneRegisterInstruction)?.registerA
        ?.takeIf { result?.opcode == Opcode.MOVE_RESULT }
        ?.takeIf { subtract?.opcode == Opcode.SUB_INT_2ADDR && subtract.registerB == it }
        ?: throw PatchException("Following load ahead: the getter's result is not taken off the item count")
    val receiver = implementation!!.registerCount - numberOfParameterRegisters
    if (receiver > 15 || threshold > 15) {
        throw PatchException("Following load ahead: v$receiver or v$threshold is past a plain call's registers")
    }
    addInstructions(
        index + 2,
        """
            invoke-static { p0, v$threshold }, $FOLLOWING_LATEST_FIRST_CLASS_DESCRIPTOR->loadAhead(Ljava/lang/Object;I)I
            move-result v$threshold
        """,
    )
}

/**
 * Latest first on Following (#226): the Following panel's two list deliveries, the first read of a
 * list and every later one. Each takes the whole list and whether the server has more, and calls
 * its FullFeedFragmentPanel counterpart. R8 names both.
 */
internal fun <M : Method> followingReadDeliveries(panelMethods: Iterable<M>): List<M> {
    val deliveries = panelMethods.filter { candidate ->
        candidate.returnType == "V" &&
            candidate.parameterTypes.map(CharSequence::toString) == listOf("Ljava/util/List;", "Z")
    }
    if (deliveries.size != 2) {
        throw PatchException("Following load ahead: expected two list deliveries on the Following panel, found ${deliveries.size}")
    }
    return deliveries
}

/**
 * The pager asks for the next read only as the reader moves, so the first read's few posts were
 * all that waited below the first video. Each delivery tells the extension, which asks
 * checkLoadMore again once it is done, while the switch is on and the server has more.
 */
internal fun MutableMethod.reportFollowingRead() {
    addInstructions(
        0,
        "invoke-static/range { p0 .. p2 }, $FOLLOWING_LATEST_FIRST_CLASS_DESCRIPTOR->delivered(Ljava/lang/Object;Ljava/util/List;Z)V",
    )
}

internal fun selectRecUserCardInsertion(
    insertion: MutableMethod?,
    surfacePresent: Boolean,
): MutableMethod? {
    if (insertion == null && surfacePresent) {
        throw PatchException(
            "Feed filter: friend_recommend_card still exists, but its insertion method was not found.",
        )
    }
    return insertion
}

/**
 * Every read of the profile ad response's `awemeList`, answered by the extension instead.
 *
 * <p>The field keeps its real name because gson fills it, and the three methods reading it on
 * each retained build (the request, the coroutine that inserts the ads and the ad measurement)
 * are all named by R8, so the reads are found by the field rather than by their methods. The
 * hook goes after the read, on the fall-through, and a branch into the next instruction keeps
 * its target: the register holds the list only on the path that read it.
 */
internal fun BytecodePatchContext.filterProfileAdResponseReads() {
    val matches = ProfileAdResponseReadFingerprint.matchAllOrNull()
        ?.filterNot { it.originalClassDef.type.startsWith("Lapp/morphe/extension/") }
        .orEmpty()
    if (matches.isEmpty()) {
        throw PatchException(
            "Feed filter: nothing reads awemeList of $PROFILE_AD_RESPONSE_DESCRIPTOR any more.",
        )
    }
    matches.forEach { match ->
        val reader = match.method
        reader.implementation!!.instructions.withIndex()
            .filter { it.value.readsProfileAdList() }
            .map { it.index }
            .asReversed()
            .forEach { index ->
                val register = reader.getInstruction<TwoRegisterInstruction>(index).registerA
                reader.addInstructions(
                    index + 1,
                    """
                        invoke-static/range {v$register .. v$register}, $EXTENSION_CLASS_DESCRIPTOR->filterProfileAdResponse(Ljava/util/List;)Ljava/util/List;
                        move-result-object v$register
                    """,
                )
            }
    }
}

private fun Instruction.readsProfileAdList(): Boolean =
    opcode == Opcode.IGET_OBJECT && getReference<FieldReference>()?.let { field ->
        field.definingClass == PROFILE_AD_RESPONSE_DESCRIPTOR &&
            field.name == "awemeList" &&
            field.type == "Ljava/util/List;"
    } == true

/**
 * Hands the Tako questions card's view, p1 of `SearchTakoSugCardAssem.onViewCreated(View)V`, to
 * the extension at every return. The view is the method's last register; a build that writes
 * over it would hand the extension something else and fail verification on the way, so that
 * build and one with no return to hook go without the hook: a [PatchException] when [required],
 * the method left as it is otherwise.
 */
internal fun MutableMethod.hideTakoSugCardAtReturns(required: Boolean) {
    fun skip(why: String) {
        if (required) throw PatchException("Feed filter: SearchTakoSugCardAssem.onViewCreated $why")
    }
    val code = implementation ?: return skip("has no implementation")
    if (code.instructions.any { it.writes(code.registerCount - 1) }) return skip("writes over its view parameter")
    val returnIndices = code.instructions.withIndex()
        .filter { it.value.opcode == Opcode.RETURN_VOID }
        .map { it.index }
    if (returnIndices.isEmpty()) return skip("has no return to hook")
    returnIndices.asReversed().forEach { returnIndex ->
        addInstructionsAtControlFlowLabel(
            returnIndex,
            "invoke-static/range {p1 .. p1}, $TAKO_AI_FILTER_CLASS_DESCRIPTOR->hideSearchSugCard(Landroid/view/View;)V",
        )
    }
}

/**
 * Hands the search card holder's view (p1) and card protocol (p4) to the extension at every
 * return of `SearchCardViewHolder.<init>`. A build that writes over either would hand the
 * extension something else, and one whose two registers no longer fit a plain invoke can't take
 * it, so that build and one with no return to hook go without the hook: a [PatchException] when
 * [required], the constructor left as it is otherwise.
 */
internal fun MutableMethod.hideSearchAnswerCardAtReturns(required: Boolean) {
    fun skip(why: String) {
        if (required) throw PatchException("Feed filter: SearchCardViewHolder.<init> $why")
    }
    val code = implementation ?: return skip("has no implementation")
    // p0 is the holder, then one register for each of the six object parameters.
    val view = code.registerCount - 6
    val protocol = code.registerCount - 3
    if (protocol > 15) return skip("keeps its parameters past v15")
    if (code.instructions.any { it.writes(view) || it.writes(protocol) }) {
        return skip("writes over its view or protocol parameter")
    }
    val returnIndices = code.instructions.withIndex()
        .filter { it.value.opcode == Opcode.RETURN_VOID }
        .map { it.index }
    if (returnIndices.isEmpty()) return skip("has no return to hook")
    returnIndices.asReversed().forEach { returnIndex ->
        addInstructionsAtControlFlowLabel(
            returnIndex,
            "invoke-static {p1, p4}, $TAKO_AI_FILTER_CLASS_DESCRIPTOR->hideSearchAnswerCard(Landroid/view/View;Ljava/lang/Object;)V",
        )
    }
}

/**
 * Hands the drama tab's feed list to the extension at every return of `SeriesFeedResp.<init>`
 * and writes the answer back (#294). The drama feed's own requests convert their answer straight
 * into this object, so the list never passes FeedItemList.getItems; the preload, the end-of-drama
 * picks and the copy helper all come through this constructor too. The list parameter p1 carries
 * the list at the return, where nothing reads it any more, so the hook needs no local. A build
 * whose first parameter isn't the list, or whose p1 sits past v15 (the field instructions name
 * four bits), fails the patch rather than writing over something else.
 */
internal fun MutableMethod.filterDramaFeedOnConstruct() {
    val code = implementationOrPatchException("Feed filter drama feed")
    if (parameterTypes.firstOrNull()?.toString() != "Ljava/util/List;") {
        throw PatchException("Feed filter: SeriesFeedResp.<init> no longer takes the feed list first")
    }
    if (code.registerCount - numberOfParameterRegisters + 1 > 15) {
        throw PatchException("Feed filter: SeriesFeedResp.<init> keeps its list parameter past v15")
    }
    val returnIndices = code.instructions.withIndex()
        .filter { it.value.opcode == Opcode.RETURN_VOID }
        .map { it.index }
        .toList()
    if (returnIndices.isEmpty()) throw PatchException("Feed filter: SeriesFeedResp.<init> has no return to hook")
    returnIndices.asReversed().forEach { returnIndex ->
        addInstructionsAtControlFlowLabel(
            returnIndex,
            """
                iget-object p1, p0, $SERIES_FEED_RESP_CLASS_DESCRIPTOR->feedItemList:Ljava/util/List;
                invoke-static/range {p1 .. p1}, $EXTENSION_CLASS_DESCRIPTOR->filterDramaFeed(Ljava/util/List;)Ljava/util/List;
                move-result-object p1
                iput-object p1, p0, $SERIES_FEED_RESP_CLASS_DESCRIPTOR->feedItemList:Ljava/util/List;
            """,
        )
    }
}

/**
 * Filters the result before the rebuilt cache stack forwards it to any callback.
 *
 * The host's one local is v0 and its only parameter is p0. A rejected payload becomes null,
 * which is the cache stack's own signal to advance to the next source. Both known normalizers
 * use two registers in all, so p0 is v1 and every field instruction remains four-bit safe.
 */
internal fun MutableMethod.filterNormalizedCacheDelivery(
    cachePayloadField: FieldReference,
    cachedAwemeField: FieldReference,
) {
    requireLocals("Feed filter", 1)
    val registers = implementation?.registerCount
        ?: throw PatchException("Feed filter: cache normalizer has no implementation")
    if (registers > 16) {
        throw PatchException(
            "Feed filter: cache normalizer holds $registers registers, and its result parameter " +
                "cannot be named by an object field instruction.",
        )
    }

    addInstructionsWithLabels(
        0,
        """
            iget-object v0, p0, $cachePayloadField
            if-eqz v0, :morphe_keep_normalized_cache_result
            iget-object v0, v0, $cachedAwemeField
            invoke-static/range {v0 .. v0}, $EXTENSION_CLASS_DESCRIPTOR->shouldKeepNormalizedCache(Lcom/ss/android/ugc/aweme/feed/model/Aweme;)Z
            move-result v0
            if-nez v0, :morphe_keep_normalized_cache_result
            const/4 v0, 0x0
            iput-object v0, p0, $cachePayloadField
        """,
        ExternalLabel("morphe_keep_normalized_cache_result", getInstruction(0)),
    )
}

private fun MutableMethod.filterChainedCacheDelivery(
    cachePayloadField: FieldReference,
    cachedAwemeField: FieldReference,
) {
    val instructions = implementation?.instructions
        ?: throw PatchException("Chained cache delivery method has no implementation")
    val payloadReadIndices = instructions.withIndex()
        .filter { (_, instruction) ->
            instruction.opcode == Opcode.IGET_OBJECT &&
                instruction.getReference<FieldReference>() == cachePayloadField
        }
        .map { it.index }
        .toList()
    if (payloadReadIndices.size != 1) {
        throw PatchException(
            "Expected one cache payload read in chained cache delivery, " +
                "found ${payloadReadIndices.size}",
        )
    }

    val payloadReadIndex = payloadReadIndices.single()
    val payloadRead = getInstruction<TwoRegisterInstruction>(payloadReadIndex)
    val payloadRegister = payloadRead.registerA
    val resultRegister = payloadRead.registerB
    val nextSourceIndex = payloadReadIndex + 2
    if (instructions.getOrNull(payloadReadIndex + 1)?.opcode != Opcode.IF_NEZ) {
        throw PatchException("Chained cache delivery no longer branches on its payload")
    }

    // The block used to do its work in the payload's own register, so both labels it re-enters
    // at were reached with a boolean sitting in a register the native path holds a reference in.
    // On 46.2.3 the instruction at each label writes that register before anything reads it
    // (index 6 and index 8 of LX/0jNU;->LIZ), so nothing was actually wrong; the block no longer
    // depends on the host doing that. A register of its own also leaves the payload read the
    // patcher branched on exactly as the host wrote it.
    val scratchRegister = getFreeRegisterProvider(
        payloadReadIndex,
        1,
        listOf(payloadRegister, resultRegister),
    ).getFreeRegister4Bit()

    addInstructionsWithLabels(
        payloadReadIndex,
        """
            iget-object v$scratchRegister, v$resultRegister, $cachePayloadField
            if-eqz v$scratchRegister, :morphe_cache_chain_native
            iget-object v$scratchRegister, v$scratchRegister, $cachedAwemeField
            invoke-static/range {v$scratchRegister .. v$scratchRegister}, $EXTENSION_CLASS_DESCRIPTOR->shouldKeepChainedCache(Lcom/ss/android/ugc/aweme/feed/model/Aweme;)Z
            move-result v$scratchRegister
            if-eqz v$scratchRegister, :morphe_cache_chain_next_source
        """,
        ExternalLabel("morphe_cache_chain_native", getInstruction(payloadReadIndex)),
        ExternalLabel("morphe_cache_chain_next_source", getInstruction(nextSourceIndex)),
    )
}

private fun MutableMethod.filterPlayLagCacheInsertion() {
    // v0 is written ahead of the host's own first instruction.
    requireLocals("Feed filter", 1)
    addInstructionsWithLabels(
        0,
        """
            invoke-static/range {p1 .. p1}, $EXTENSION_CLASS_DESCRIPTOR->shouldKeepPlayLagCache(Lcom/ss/android/ugc/aweme/feed/model/Aweme;)Z
            move-result v0
            if-nez v0, :morphe_keep_play_lag_cache_item
            return-void
        """,
        ExternalLabel("morphe_keep_play_lag_cache_item", getInstruction(0)),
    )
}

internal fun MutableMethod.filterReachBottomCacheDelivery(
    cachePayloadField: FieldReference,
    cachedAwemeField: FieldReference,
    cacheSuccessField: FieldReference,
) {
    // v0 and v1 are written ahead of the host's own first instruction.
    requireLocals("Feed filter", 2)
    addInstructions(
        0,
        """
            move-object/from16 v0, p1
            iget-object v0, v0, $cachePayloadField
            if-eqz v0, :morphe_keep_reach_bottom_cache_result
            iget-object v0, v0, $cachedAwemeField
            invoke-static/range {v0 .. v0}, $EXTENSION_CLASS_DESCRIPTOR->shouldKeepReachBottomCache(Lcom/ss/android/ugc/aweme/feed/model/Aweme;)Z
            move-result v0
            if-nez v0, :morphe_keep_reach_bottom_cache_result
            const/4 v0, 0x0
            move-object/from16 v1, p1
            iput-boolean v0, v1, $cacheSuccessField
            :morphe_keep_reach_bottom_cache_result
            nop
        """,
    )
}

/** The parameters of the final feed insertion payload constructor, sorted so order does not matter. */
private val INSERTION_PAYLOAD_PARAMETERS =
    listOf("I", "Ljava/lang/String;", "Ljava/util/List;").sorted()

/**
 * Whether the method is the payload's constructor: an int, a feed key and a list, in whatever
 * order this build's R8 put them.
 *
 * <p>The static factory beside it takes the same three, so being a `<init>` returning void is
 * what separates them, not the parameters.
 */
internal fun Method.isInsertionPayloadConstructor() =
    name == "<init>" &&
        returnType == "V" &&
        parameterTypes.map(CharSequence::toString).sorted() == INSERTION_PAYLOAD_PARAMETERS

/**
 * The `pN` the feed key arrives in, which is whichever parameter is the String.
 *
 * <p>It was `p2` on 46.2.3 and the constructor takes `(int, List, String)` on 46.7.3 and 46.8.3,
 * so a written `p2` would have handed a List to something that takes a String. Registers are
 * counted rather than indexed, because a wide parameter takes two of them.
 */
internal fun MutableMethod.insertionPayloadKeyRegister(): String {
    val keyIndex = parameterTypes.indexOfFirst { it.toString() == "Ljava/lang/String;" }
    if (keyIndex < 0) {
        throw PatchException(
            "Final feed insertion payload constructor takes no feed key: $parameterTypes",
        )
    }
    var register = if (AccessFlags.STATIC.value and accessFlags != 0) 0 else 1
    parameterTypes.take(keyIndex).forEach { register += if (it == "J" || it == "D") 2 else 1 }
    return "p$register"
}

/**
 * The provider's request-type getter, as the LIVE page handler calls it, written for an invoke.
 *
 * <p>The handler loads `following_window_live_cell_loadmore`, asks the provider (its first
 * parameter, p0) for the request type through a no-argument String getter, and compares the two,
 * so the first such virtual call after that load is the getter (#212). It has to be the
 * provider's own, since the hook calls it on p0 without a cast. The strings sit in the handler's
 * fingerprint, so a build that renames them never gets this far.
 */
internal fun MutableMethod.liveRequestTypeGetter(): String {
    val load = indexOfFirstInstructionOrThrow {
        (opcode == Opcode.CONST_STRING || opcode == Opcode.CONST_STRING_JUMBO) &&
            getReference<StringReference>()?.string == "following_window_live_cell_loadmore"
    }
    val call = indexOfFirstInstructionOrThrow(load) {
        (opcode == Opcode.INVOKE_VIRTUAL || opcode == Opcode.INVOKE_VIRTUAL_RANGE) &&
            getReference<MethodReference>()?.let { it.returnType == "Ljava/lang/String;" && it.parameterTypes.isEmpty() } == true
    }
    val getter = getInstruction<ReferenceInstruction>(call).getReference<MethodReference>()!!
    val provider = parameterTypes.firstOrNull()?.toString()
    if (getter.definingClass != provider) {
        throw PatchException(
            "Feed filter: the LIVE page handler's request-type getter ${getter.definingClass}->${getter.name} " +
                "is not the provider's ($provider)",
        )
    }
    return "${getter.definingClass}->${getter.name}()Ljava/lang/String;"
}

private fun MutableMethod.filterLateInsertedAds(payloadType: String) {
    val listStoreIndices = implementation?.instructions?.withIndex()
        ?.filter { (_, instruction) ->
            instruction.opcode == Opcode.IPUT_OBJECT &&
                instruction.getReference<FieldReference>()?.let { reference ->
                    reference.definingClass == payloadType &&
                        reference.type == "Ljava/util/List;"
                } == true
        }
        ?.map { it.index }
        ?.toList()
        ?: throw PatchException("Final feed insertion payload constructor has no implementation")
    if (listStoreIndices.size != 1) {
        throw PatchException(
            "Expected one List field store in final feed insertion payload constructor, " +
                "found ${listStoreIndices.size}",
        )
    }

    // The register the store actually reads from, not p3. They are the same on 46.2.3 and the
    // filtered list would have gone nowhere on a build that assembled the list somewhere else.
    val listStoreIndex = listStoreIndices.single()
    val listRegister = getInstruction<TwoRegisterInstruction>(listStoreIndex).registerA

    val call = callThroughLocals(
        "Feed filter",
        "invoke-static",
        "$EXTENSION_CLASS_DESCRIPTOR->filterLateInsertedAds(Ljava/lang/String;Ljava/util/List;)Ljava/util/List;",
        false,
        objectIn(insertionPayloadKeyRegister()),
        objectIn("v$listRegister"),
    )

    addInstructions(
        listStoreIndex,
        """
            $call
            move-result-object v$listRegister
        """,
    )
}

private fun MutableMethod.filterProfileAdsAfterNativeTransform() {
    val instructions = implementation?.instructions
        ?: throw PatchException("Profile video result method has no implementation")
    val transformIndices = instructions.withIndex()
        .filter { (index, instruction) ->
            instruction.getReference<MethodReference>()?.let { reference ->
                reference.definingClass == definingClass &&
                    reference.parameterTypes == listOf("Ljava/util/List;") &&
                    reference.returnType == "Ljava/util/List;" &&
                    instructions.getOrNull(index + 1)?.opcode == Opcode.MOVE_RESULT_OBJECT
            } == true
        }
        .map { it.index }
        .toList()
    if (transformIndices.size != 1) {
        throw PatchException(
            "Expected one native profile list transform in $definingClass->$name, " +
                "found ${transformIndices.size}",
        )
    }

    val resultIndex = transformIndices.single() + 1
    val resultRegister = getInstruction<OneRegisterInstruction>(resultIndex).registerA
    addInstructions(
        resultIndex + 1,
        """
            invoke-static/range {v$resultRegister .. v$resultRegister}, $EXTENSION_CLASS_DESCRIPTOR->filterProfileAds(Ljava/util/List;)Ljava/util/List;
            move-result-object v$resultRegister
        """,
    )
}

private fun MutableMethod.filterProfileDetailAdEvent() {
    val pagerUpdateIndices = implementation?.instructions?.withIndex()
        ?.filter { (_, instruction) ->
            instruction.getReference<MethodReference>()?.let { reference ->
                reference.definingClass ==
                    "Lcom/ss/android/ugc/aweme/detail/platform/IDetailPageAbility;" &&
                    reference.parameterTypes == listOf("Ljava/util/List;") &&
                    reference.returnType == "V"
            } == true
        }
        ?.map { it.index }
        ?.toList()
        ?: throw PatchException("Profile detail ad event method has no implementation")
    if (pagerUpdateIndices.size != 1) {
        throw PatchException(
            "Expected one profile detail pager list update in $definingClass->$name, " +
                "found ${pagerUpdateIndices.size}",
        )
    }

    val pagerUpdateIndex = pagerUpdateIndices.single()
    val pagerUpdate = getInstruction<FiveRegisterInstruction>(pagerUpdateIndex)
    if (pagerUpdate.registerCount != 2) {
        throw PatchException(
            "Expected profile detail pager update to use receiver and list registers, " +
                "found ${pagerUpdate.registerCount}",
        )
    }

    val listRegister = pagerUpdate.registerD
    addInstructionsAtControlFlowLabel(
        pagerUpdateIndex,
        """
            invoke-static/range {v$listRegister .. v$listRegister}, $AD_ROUTES->filter(Ljava/util/List;)Ljava/util/List;
            move-result-object v$listRegister
        """,
    )
}

/** The cold start's orchestrator, a method of its own, found by what it calls. */
private fun BytecodePatchContext.findColdStartOrchestrators(golden: Method, offline: Method): List<MutableMethod> {
    val sites = invokeSitesOf(setOf(golden.coldStartCall(), offline.coldStartCall()), static = true)
    val calls = sites.groupBy { it.method.coldStartCall() }.values.associate { group ->
        mutableClassDefBy(group.first().owner).findMutableMethodOf(group.first().method) to
            group.map { it.target }.toSet()
    }
    return coldStartOrchestrators(golden, offline, calls)
}

private const val AD_ROUTES = "Lapp/morphe/extension/tiktok/feedfilter/AdRoutes;"

private fun MutableMethod.skipAds(exit: String) {
    check(implementation!!.registerCount > numberOfParameterRegisters)
    addInstructionsWithLabels(0, """
        invoke-static {}, $AD_ROUTES->enabled()Z
        move-result v0
        if-eqz v0, :native
        $exit
    """, ExternalLabel("native", getInstruction(0)))
}
