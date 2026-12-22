package app.morphe.extension.tiktok.feedfilter;

import com.ss.android.ugc.aweme.feed.model.Aweme;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/** Late insertions and mixed search rows never pass through FeedItemList. */
public final class AdRoutes {
    private static final AdsFilter ADS = new AdsFilter();

    public static boolean enabled() {
        return ADS.getEnabled();
    }

    private static Object field(Object row, String name) {
        for (Class<?> type = row.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(row);
            } catch (NoSuchFieldException ignored) {
                // Some search releases put the payload on the parent model.
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                break;
            }
        }
        return null;
    }

    private static boolean ad(Object row) {
        if (row == null) return false;
        try {
            if (row instanceof Aweme) return ADS.getFiltered((Aweme) row);
            if (!row.getClass().getName().contains("SearchMixFeed")) return false;
            try {
                if (Boolean.TRUE.equals(row.getClass().getMethod("isAdOrContainAd").invoke(row))) {
                    return true;
                }
            } catch (ReflectiveOperationException ignored) {
                // Fall back to explicit ad payloads.
            }
            if (field(row, "multiAdCard") != null || field(row, "aiAdCard") != null
                    || field(row, "brandZoneCard") != null || field(row, "preciseAd") != null) return true;
            Object video = field(row, "aweme");
            return video instanceof Aweme && ADS.getFiltered((Aweme) video);
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    public static List<?> filter(List<?> items) {
        if (items == null || items.isEmpty() || !enabled()) return items;
        ArrayList<Object> kept = null;
        int index = 0;
        for (Object item : items) {
            if (ad(item)) {
                if (kept == null) kept = new ArrayList<>(items.subList(0, index));
            } else if (kept != null) {
                kept.add(item);
            }
            index++;
        }
        return kept == null ? items : kept;
    }
}
