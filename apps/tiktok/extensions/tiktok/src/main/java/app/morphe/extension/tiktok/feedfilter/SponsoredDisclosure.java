package app.morphe.extension.tiktok.feedfilter;

import java.util.Locale;
import java.util.regex.Pattern;

import static app.morphe.extension.tiktok.blockauthor.Reflect.property;

/** Server disclosures can be present even when the post has no raw ad. */
final class SponsoredDisclosure {
    private static final Pattern SPACE = Pattern.compile("[\\s\\p{Z}\\u200b]+");
    private static final Pattern LABEL = Pattern.compile(
            "(?:(?:nội dung |video )?(?:được )?tài trợ|quảng cáo|(?:quan hệ )?đối tác (?:có )?trả phí"
            + "|nội dung quảng bá|sponsored(?: content)?|paid (?:partnership|promotion|content)"
            + "|promoted|advertisement|ad)(?:$| [·•|:–—-] ?.*|:.*| (?:by|with|bởi|với) .+)");

    static boolean matches(Object item) {
        Object commerce = property(item, "getCommerceVideoAuthInfo", "commerceVideoAuthInfo");
        if (commerce != null && (id(property(commerce, "getAdId", "adId"))
                || (id(property(commerce, "getAdvId", "advId"))
                    && id(property(commerce, "getCreativeId", "creativeId")))
                || Boolean.TRUE.equals(property(commerce, "isContextualAd", "isContextualAd"))
                || Boolean.TRUE.equals(property(commerce, "isDiversionAd", "isDiversionAd"))
                || Boolean.TRUE.equals(property(commerce, "isPseudoAd", "isPseudoAd"))
                || property(commerce, "getPseudoAdData", "pseudoAdData") != null
                || label(property(commerce, "getEcSearchBoBcLabelText", "ecSearchBoBcLabelText")))) return true;
        // Inspect TikTok's badge models only. Captions can discuss ads on ordinary videos.
        return badges(property(item, "getTextVideoLabels", "textVideoLabels"))
                || badges(property(item, "getTextTopLabels", "textTopLabels"))
                || badges(property(item, "getHybridLabels", "hybridLabels"))
                || badges(property(item, "getVideoLabels", "videoLabels"));
    }

    private static boolean id(Object value) {
        if (value == null) return false;
        String s = value.toString().trim();
        return !s.isEmpty() && !"0".equals(s) && !"-1".equals(s) && !"null".equalsIgnoreCase(s);
    }

    private static boolean badges(Object list) {
        if (!(list instanceof Iterable<?>)) return false;
        for (Object badge : (Iterable<?>) list) {
            if (badge != null && (label(badge) || label(property(badge, "getLabelName", "labelName"))
                    || label(property(badge, "getText", "text")))) return true;
        }
        return false;
    }

    private static boolean label(Object value) {
        if (!(value instanceof CharSequence)) return false;
        String text = SPACE.matcher(value.toString()).replaceAll(" ").trim().toLowerCase(Locale.ROOT);
        return LABEL.matcher(text).matches();
    }
}
