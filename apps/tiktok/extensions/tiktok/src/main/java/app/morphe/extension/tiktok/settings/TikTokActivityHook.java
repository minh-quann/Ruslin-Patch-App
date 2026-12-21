/*
 * Forked from:
 * https://github.com/ReVanced/revanced-patches/blob/377d4e15016296b45d809697f7f69bce74badd3a/extensions/tiktok/src/main/java/app/revanced/extension/tiktok/settings/TikTokActivityHook.java
 * Mirror, since GitHub blocks the original: https://gitlab.com/ReVanced/revanced-patches/-/blob/main/extensions/tiktok/src/main/java/app/revanced/extension/tiktok/settings/TikTokActivityHook.java
 */

package app.morphe.extension.tiktok.settings;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.FrameLayout;
import app.morphe.extension.tiktok.settings.preference.SettingsUi;

import java.util.List;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

import com.bytedance.ies.ugc.aweme.commercialize.compliance.personalization.AdPersonalizationActivity;


@SuppressWarnings({"deprecation", "unused"})
public class TikTokActivityHook {
    private static final String SETTINGS_ACTION = "morphe_settings";
    private static final String SETTINGS_EXTRA = "morphe";
    private static final String SETTINGS_SECTION_EXTRA = "morphe_settings_section";
    /** The row the opened page scrolls to and flashes; the fragment reads the same name. */
    private static final String SETTINGS_TARGET_KEY_EXTRA = "morphe_settings_target_key";
    private static final String SETTINGS_PAGE_EXTRA = "hushfeed_settings_page";

    public static boolean showSettingsRow() {
        return true;
    }

    public static void addSettingsRowFirst(List<Object> rows, Object row) {
        if (showSettingsRow()) rows.add(0, row);
    }

    /** Same as {@link #addSettingsRowFirst} for builds that append the row at the end. */
    public static void addSettingsRowLast(List<Object> rows, Object row) {
        if (showSettingsRow()) rows.add(row);
    }

    /***
     * Initialize the settings menu.
     * @param base The activity to initialize the settings menu on.
     * @return Whether the settings menu should be initialized.
     */
    public static boolean initialize(AdPersonalizationActivity base) {
        Intent intent = base.getIntent();
        Bundle extras = intent.getExtras();
        if ((extras == null || !extras.getBoolean(SETTINGS_EXTRA, false)) && !SETTINGS_ACTION.equals(intent.getAction())) {
            return false;
        }

        SettingsUi.syncDarkMode(base);
        FrameLayout settingsSurface = new FrameLayout(base);
        settingsSurface.setBackgroundColor(SettingsUi.background());
        SystemBarInsets.applyTo(settingsSurface);
        settingsSurface.addView(new RuslinSettingsScreen(base));
        base.setContentView(settingsSurface);
        new SystemBackHandler("RuslinSettingsBackCallback")
                .registerUntilDetached(base, settingsSurface, () -> handleBackPressed(base));

        return true;
    }

    public static boolean handleBackPressed(AdPersonalizationActivity activity) {
        Intent intent = activity.getIntent();
        if (intent == null
                || (!SETTINGS_ACTION.equals(intent.getAction())
                && !intent.getBooleanExtra(SETTINGS_EXTRA, false))) {
            return false;
        }

        RuslinSettingsScreen screen = activity.getWindow().getDecorView().findViewWithTag(RuslinSettingsScreen.class);
        if (screen != null && screen.backToMenu()) return true;
        activity.finish();
        return true;
    }

    private static void startSettingsActivity() {
        startSettingsActivity(null, null, null);
    }

    /** Opens the extension settings at their home page. */
    public static void openSettings() {
        startSettingsActivity(null, null, null);
    }

    /** Opens the extension settings directly at the feed-filter page. */
    public static void openFeedFilterSettings() {
        startSettingsActivity("FEED_FILTER", null, null);
    }

    /** Opens one settings page scrolled to, and flashing, the row with this setting key. */
    public static void openSettingsRow(String section, String settingKey) {
        startSettingsActivity(section, settingKey, null);
    }

    /**
     * Opens the settings on the page a restart was pressed on, the way the Home tab's long press
     * opens them, with the home page under it.
     */
    public static void openSettingsPage(String page) {
        startSettingsActivity(null, null, page);
    }

    private static void startSettingsActivity(String section, String settingKey, String page) {
        Context appContext = Utils.getContext();
        if (appContext != null) {
            Intent intent = new Intent(appContext, AdPersonalizationActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            intent.setAction(SETTINGS_ACTION);
            intent.putExtra(SETTINGS_EXTRA, true);
            if (section != null) {
                intent.putExtra(SETTINGS_SECTION_EXTRA, section);
            }
            if (settingKey != null) {
                intent.putExtra(SETTINGS_TARGET_KEY_EXTRA, settingKey);
            }
            if (page != null) {
                intent.putExtra(SETTINGS_PAGE_EXTRA, page);
            }
            appContext.startActivity(intent);
        } else {
            Logger.printDebug(() -> "Utils.getContext() return null");
        }
    }
}
