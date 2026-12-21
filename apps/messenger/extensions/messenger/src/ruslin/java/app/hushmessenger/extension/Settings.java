package app.hushmessenger.extension;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;

/** Only selected patches install calls to these helpers. No preferences or settings UI. */
public final class Settings {
    private Settings() {}
    public static Context appContext;
    public static boolean enabled(String key) { return "liquid_glass".equals(key); }
    public static boolean hideMetaAi() { return true; }
    public static boolean hideMetaAiTab() { return true; }
    public static Object hideMetaAiRow(Object original, Object disabled) { return disabled; }
    public static boolean metaAiSearchHint(boolean original) { return false; }

    public static <T> List<T> visibleTabs(List<T> tabs) {
        if (tabs == null) return null;
        List<T> result = new ArrayList<>(tabs.size());
        for (T tab : tabs) {
            if (tab instanceof Enum<?> item && ("AI".equals(item.name()) || "MUSE".equals(item.name()))) continue;
            result.add(tab);
        }
        return result.isEmpty() || result.size() == tabs.size() ? tabs : result;
    }
}
