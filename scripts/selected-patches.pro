# Morphe discovers public static patch getters in both JVM classes and Android DEX.
# Keep only these entry points plus their transitive implementation dependencies.
-dontobfuscate
-dontoptimize
-dontwarn **
-keepattributes *Annotation*,InnerClasses,EnclosingMethod,Signature,Exceptions,SourceFile,LineNumberTable
-keep class app.buwin.bundle.facebook.patches.facebook.navigation.bottomtabbar.BottomTabBarPatchKt { public static *** getBottomTabBarPatch(); }
-keep class app.buwin.bundle.facebook.patches.facebook.layout.theme.AmoledThemePatchKt { public static *** getAmoledThemePatch(); }
-keep class app.buwin.bundle.facebook.patches.facebook.misc.appicons.UnlockAppIconsPatchKt { public static *** getUnlockAppIconsPatch(); }
-keep class app.buwin.bundle.facebook.patches.facebook.ads.sponsored**.HideSponsored*PatchKt { public static *** getHideSponsored*Patch(); }
-keep class app.buwin.bundle.instagram.patches.instagram.misc.glass.GlassTabBarPatchKt { public static *** getGlassTabBarPatch(); }
-keep class app.buwin.bundle.instagram.patches.instagram.misc.theme.PureBlackPatchKt { public static *** getPureBlackPatch(); }
-keep class app.buwin.bundle.instagram.patches.instagram.ads.HideAdsPatchKt { public static *** getHideAdsPatch(); }
-keep class app.buwin.bundle.facebook.patches.facebook.chats.OpenMessengerFromTopBarPatchKt { public static *** getOpenMessengerFromTopBarPatch(); }
# Keep virtual overrides invoked from the patcher, including Kotlin bridges.
-keepclassmembers class app.buwin.bundle.** {
    !static <methods>;
}

-keep class app.buwin.bundle.tiktok.patches.tiktok.captchapopup.HideCaptchaPopupsPatchKt { public static *** getHideCaptchaPopupsPatch(); }
-keep class app.buwin.bundle.tiktok.patches.tiktok.feedfilter.FeedFilterPatchKt { public static *** getFeedFilterPatch(); }
-keep class app.buwin.bundle.tiktok.patches.tiktok.interaction.hdupload.AlwaysUploadHdPatchKt { public static *** getAlwaysUploadHdPatch(); }
-keep class app.buwin.bundle.tiktok.patches.tiktok.interaction.publishdate.AlwaysShowPublishDatePatchKt { public static *** getAlwaysShowPublishDatePatch(); }
-keep class app.buwin.bundle.tiktok.patches.tiktok.interaction.resume.ResumeVideoAfterScrollPatchKt { public static *** getResumeVideoAfterScrollPatch(); }
-keep class app.buwin.bundle.tiktok.patches.tiktok.interaction.seekbar.ShowSeekbarPatchKt { public static *** getShowSeekbarPatch(); }
-keep class app.buwin.bundle.tiktok.patches.tiktok.interaction.seekbar.ShowSeekbarPatchKt { public static *** getShowSeekbarThumbnailPatch(); }
-keep class app.buwin.bundle.tiktok.patches.tiktok.interaction.speed.PlaybackSpeedPatchKt { public static *** getPlaybackSpeedPatch(); }
-keep class app.buwin.bundle.tiktok.patches.tiktok.interaction.systemfont.SystemFontPatchKt { public static *** getSystemFontPatch(); }
-keep class app.buwin.bundle.tiktok.patches.tiktok.interaction.videooverlays.HideVideoOverlaysPatchKt { public static *** getHideVideoOverlaysPatch(); }
-keep class app.buwin.bundle.tiktok.patches.tiktok.misc.comment.CopyCommentsWithoutUsernamePatchKt { public static *** getCopyCommentsWithoutUsernamePatch(); }
-keep class app.buwin.bundle.tiktok.patches.tiktok.misc.inbox.SuggestedVideoPushBlockPatchKt { public static *** getSuggestedVideoPushBlockPatch(); }
-keep class app.buwin.bundle.tiktok.patches.tiktok.misc.optimizer.OptimizerBytecodePatchesKt { public static *** getInstantLaunchSplashBlockerPatch(); }
-keep class app.buwin.bundle.tiktok.patches.tiktok.misc.optimizer.ResourceOptimizerPatchesKt { public static *** getLanguagePackPurgerPatch(); }
-keep class app.buwin.bundle.tiktok.patches.tiktok.misc.settings.SettingsPatchKt { public static *** getSettingsPatch(); }
-keep class app.buwin.bundle.tiktok.patches.tiktok.profile.ShowFollowStatusPatchKt { public static *** getShowFollowStatusPatch(); }
-keep class app.buwin.bundle.tiktok.patches.tiktok.promobanners.HideFloatingPromotionsPatchKt { public static *** getHideFloatingPromotionsPatch(); }
-keep class app.buwin.bundle.facebook.patches.facebook.menu.HideDatingPatchKt { public static *** getHideDatingPatch(); }
-keep class app.hushmessenger.patches.controls.LiquidGlassPatchKt {
    public static *** getLiquidGlassPatch();
    public static *** getRuslinMetaAiPatch();
    public static *** getFacebookLinksPatch();
    public static *** getHideQuickSendPatch();
    public static *** getHideInboxInstantsButtonPatch();
}
-keep class app.hushmessenger.patches.controls.LiquidGlassPatchKt$** { *; }
