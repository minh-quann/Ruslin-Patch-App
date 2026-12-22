package app.morphe.extension.tiktok.feedfilter;

import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SponsoredDisclosureTest {
    public static class Post {
        public List<?> textVideoLabels, textTopLabels, hybridLabels, videoLabels;
        public String desc, adId, advId, creativeId;
        public boolean isContextualAd, isDiversionAd, isAdvPromotable;
        public Object getCommerceVideoAuthInfo() { return this; }
    }

    @Test public void localizedBadgesWithoutAdFlag() {
        Post p = new Post();
        p.textVideoLabels = Collections.singletonList(new Object() {
            public String getLabelName() { return " Được\u00a0tài trợ "; }
        });
        assertTrue(SponsoredDisclosure.matches(p));
        p.textVideoLabels = null;
        p.hybridLabels = Collections.singletonList(new Object() { public String text = "SPONSORED by A"; });
        assertTrue(SponsoredDisclosure.matches(p));
        p.hybridLabels = null;
        p.textTopLabels = Collections.singletonList("Quan hệ đối tác có trả phí với A");
        assertTrue(SponsoredDisclosure.matches(p));
        p.textTopLabels = null;
        p.videoLabels = Collections.singletonList("Ad");
        assertTrue(SponsoredDisclosure.matches(p));
    }

    @Test public void campaignSignalsWithoutLabels() {
        Post p = new Post();
        p.adId = "123";
        assertTrue(SponsoredDisclosure.matches(p));
        p.adId = "0";
        p.advId = "321";
        assertFalse(SponsoredDisclosure.matches(p));
        p.creativeId = "456";
        assertTrue(SponsoredDisclosure.matches(p));
        p.creativeId = null;
        p.isContextualAd = true;
        assertTrue(SponsoredDisclosure.matches(p));
        p.isContextualAd = false;
        p.isDiversionAd = true;
        assertTrue(SponsoredDisclosure.matches(p));
    }

    @Test public void ordinaryCaptionsAndEligibilityAreNotSponsorship() {
        Post p = new Post();
        p.desc = "Được tài trợ";
        p.isAdvPromotable = true;
        p.adId = "0";
        p.hybridLabels = Collections.singletonList("Adventure");
        assertFalse(SponsoredDisclosure.matches(p));
    }
}
