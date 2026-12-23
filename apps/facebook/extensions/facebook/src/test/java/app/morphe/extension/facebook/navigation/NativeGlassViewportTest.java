package app.morphe.extension.facebook.navigation;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.SurfaceView;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {35, 37}, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NativeGlassViewportTest {
    private static final class ReelsFixture implements AutoCloseable {
        final org.robolectric.android.controller.ActivityController<Activity> activity=Robolectric.buildActivity(Activity.class).setup().visible();
        final FrameLayout root=new FrameLayout(activity.get());
        android.view.WindowInsets reportedInsets;
        final androidx.viewpager.widget.ViewPager pager=new androidx.viewpager.widget.ViewPager(activity.get()) {
            @Override public android.view.WindowInsets getRootWindowInsets() {
                return reportedInsets == null ? super.getRootWindowInsets() : reportedInsets;
            }
        };
        final FrameLayout tab=new FrameLayout(activity.get());
        final androidx.recyclerview.widget.RecyclerView list=new androidx.recyclerview.widget.RecyclerView(activity.get(),true);
        final FrameLayout page=new FrameLayout(activity.get());
        final FrameLayout next=new FrameLayout(activity.get());
        final FrameLayout overlay=new FrameLayout(activity.get());
        final View rail=new View(activity.get());
        final android.view.TextureView player=new android.view.TextureView(activity.get());
        final FrameLayout pause=new FrameLayout(activity.get());
        final android.widget.SeekBar seek=new android.widget.SeekBar(activity.get());
        final FrameLayout bar=new FrameLayout(activity.get());
        final View reelsTab=new View(activity.get());
        final View profileTab=new View(activity.get());
        final NativeGlassViewport state=new NativeGlassViewport();
        ReelsFixture() {
            reelsTab.setId(0x7f0a2291);
            profileTab.setId(0x7f0a2103);
            bar.addView(reelsTab);
            bar.addView(profileTab);
            reelsTab.setSelected(true);
            root.setBackgroundColor(android.graphics.Color.BLACK);
            pager.setPadding(0,0,0,56);
            page.setBackgroundColor(android.graphics.Color.RED);next.setBackgroundColor(android.graphics.Color.BLUE);
            page.addView(player,new FrameLayout.LayoutParams(-1,-1));
            overlay.addView(rail,new FrameLayout.LayoutParams(60,350,Gravity.RIGHT));
            page.addView(overlay,new FrameLayout.LayoutParams(-1,400,Gravity.BOTTOM));
            list.addView(page,new FrameLayout.LayoutParams(-1,944));
            var following=new FrameLayout.LayoutParams(-1,944);following.topMargin=944;
            list.addView(next,following);
            tab.addView(list,new FrameLayout.LayoutParams(-1,-1));
            pause.addView(seek,new FrameLayout.LayoutParams(-1,40,Gravity.BOTTOM));
            pause.setVisibility(View.GONE);tab.addView(pause,new FrameLayout.LayoutParams(-1,400,Gravity.BOTTOM));
            pager.addView(tab,new FrameLayout.LayoutParams(-1,-1));
            var frame=new FrameLayout.LayoutParams(-1,1000);frame.topMargin=24;root.addView(pager,frame);
            root.addView(bar,new FrameLayout.LayoutParams(-1,80,Gravity.BOTTOM));
            activity.get().setContentView(root);layout();
        }
        void layout(){
            View decor=activity.get().getWindow().getDecorView();
            decor.measure(View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1024,View.MeasureSpec.EXACTLY));
            decor.layout(0,0,600,1024);
            root.measure(View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1024,View.MeasureSpec.EXACTLY));root.layout(0,0,600,1024);
        }
        public void close(){state.restore();activity.close();}
    }
    @Test public void profileWithoutReelsTabDrawsUnderGlassEvenWithVideoRail() {
        try (var f = new ReelsFixture()) {
            f.bar.removeView(f.reelsTab);
            f.profileTab.setSelected(true);
            assertSame(f.list, NativeReelsViewport.findList(f.pager));
            f.state.update(f.bar);
            assertEquals(0, f.pager.getPaddingBottom());
            assertNull(f.pager.getClipBounds());
        }
    }

    @Test public void leavingReelsForProfileRestoresViewportWithCachedVideo() {
        try (var f = new ReelsFixture()) {
            f.state.update(f.bar);
            assertEquals(56, f.pager.getPaddingBottom());
            f.reelsTab.setSelected(false);
            f.profileTab.setSelected(true);
            f.state.update(f.bar);
            assertEquals(0, f.pager.getPaddingBottom());
            assertNull(f.pager.getClipBounds());
            assertEquals(1f, f.player.getScaleY(), 0f);
            f.profileTab.setSelected(false);
            f.reelsTab.setSelected(true);
            f.state.update(f.bar);
            assertEquals(56, f.pager.getPaddingBottom());
        }
    }

    @Test public void reelsKeepsNativeStrideAndClipsThePreloadedPageUnderFloatingTabs() {
        try(var f=new ReelsFixture()) {
            assertSame(f.list,NativeReelsViewport.findList(f.pager));
            for(int i=0;i<5;i++){f.state.update(f.bar);f.layout();}
            assertEquals("native page reserve must not be cleared for Reels",56,f.pager.getPaddingBottom());
            assertEquals("not a feed list: no synthetic glass padding",0,f.list.getPaddingBottom());
            assertEquals(944,f.page.getHeight());assertEquals(944,f.next.getTop());
            int[] pagerAt=new int[2];f.pager.getLocationOnScreen(pagerAt);
            assertTrue(pagerAt[1]>0);
            int[] barAt=new int[2];f.bar.getLocationOnScreen(barAt);
            int seam=barAt[1]-Math.round(4*f.bar.getResources().getDisplayMetrics().density);
            int[] listAt=new int[2];f.list.getLocationOnScreen(listAt);
            assertEquals(new android.graphics.Rect(0,-pagerAt[1],600,seam-listAt[1]),f.list.getClipBounds());
            var bitmap=android.graphics.Bitmap.createBitmap(600,1024,android.graphics.Bitmap.Config.ARGB_8888);
            f.root.draw(new android.graphics.Canvas(bitmap));
            assertEquals("footer must not paint the next reel blue",android.graphics.Color.BLACK,bitmap.getPixel(10,990));
        }
    }
    @Test public void reelsPausePanelAndCaptionMoveAsGroupsWithoutChangingVideoOrPageStride() {
        try(var f=new ReelsFixture()) {
            f.state.update(f.bar);float scale=f.player.getScaleY();float videoY=f.player.getTranslationY();
            float caption=f.overlay.getTranslationY();assertEquals(0f,caption,0f);
            assertEquals("do not translate individual rail buttons",0f,f.rail.getTranslationY(),0f);
            f.pause.setVisibility(View.VISIBLE);f.layout();
            for(int i=0;i<10;i++)f.state.update(f.bar);
            int[] at=new int[2];f.seek.getLocationOnScreen(at);
            int[] barAt=new int[2];f.bar.getLocationOnScreen(barAt);
            assertEquals("track stays 12dp above the capsule, not above its host",
                barAt[1]-4*f.bar.getResources().getDisplayMetrics().density,
                trackCenter(f.seek),1.1f);
            assertEquals(scale,f.player.getScaleY(),0.001f);assertEquals(videoY,f.player.getTranslationY(),1f);
            assertEquals(944,f.page.getHeight());
            f.pause.setVisibility(View.GONE);f.state.update(f.bar);
            assertEquals("hidden pause panel releases its offset",0f,f.pause.getTranslationY(),0f);
            assertEquals(caption,f.overlay.getTranslationY(),0.001f);
        }
    }
    @Test public void edgeToEdgeReelsUsesStatusInsetsWhenPagerStartsAtZero() {
        try(var f=new ReelsFixture()) {
            f.reportedInsets=new android.view.WindowInsets.Builder()
                .setInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars(),android.graphics.Insets.of(0,24,0,0)).build();
            ((FrameLayout.LayoutParams)f.pager.getLayoutParams()).topMargin=0;
            ((FrameLayout.LayoutParams)f.player.getLayoutParams()).topMargin=24;
            f.layout();
            int[] rootAt=new int[2];f.root.getLocationOnScreen(rootAt);
            f.root.setTranslationY(-rootAt[1]); // Remove the test Activity theme's own top inset.
            int[] before=new int[2];f.player.getLocationOnScreen(before);assertEquals(24,before[1]);
            assertEquals(24,NativeReelsViewport.statusInset(f.pager,0));
            f.state.update(f.bar);float scale=f.player.getScaleY();assertTrue(scale>1f);
            int[] after=new int[2];f.player.getLocationOnScreen(after);
            assertEquals("decoder must reach screen top",0,after[1]);
            for(int i=0;i<10;i++)f.state.update(f.bar);
            assertEquals(scale,f.player.getScaleY(),0.001f);
            assertEquals("page stride stays native",944,f.page.getHeight());
            f.state.restore();assertEquals(1f,f.player.getScaleY(),0f);
            assertEquals(0f,f.player.getTranslationY(),0f);
        }
    }

    private static float trackCenter(android.widget.SeekBar track) {
        int[] pos=new int[2];track.getLocationOnScreen(pos);
        var drawable=track.getProgressDrawable();
        return pos[1]+(drawable!=null && drawable.getBounds().height()>0
            ? track.getPaddingTop()+drawable.getBounds().exactCenterY()
            : track.getPaddingTop()+(track.getHeight()-track.getPaddingTop()-track.getPaddingBottom())*.5f);
    }
    @Test public void nativeStatusScrimAndShortNineBySixteenDecoderReachBothEdges() {
        try(var f=new ReelsFixture()) {
            int[] rootAt=new int[2];f.root.getLocationOnScreen(rootAt);f.root.setTranslationY(-rootAt[1]);
            f.reportedInsets=new android.view.WindowInsets.Builder()
                .setInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars(),android.graphics.Insets.of(0,24,0,0)).build();
            f.player.setLayoutParams(new FrameLayout.LayoutParams(-1,820));
            View statusScrim=new View(f.activity.get());statusScrim.setAlpha(.8f);
            f.root.addView(statusScrim,new FrameLayout.LayoutParams(-1,24));
            View header=new View(f.activity.get());var headerParams=new FrameLayout.LayoutParams(-1,50);headerParams.topMargin=24;
            f.root.addView(header,headerParams);f.pause.setVisibility(View.VISIBLE);f.pause.setTranslationY(-100f);f.layout();
            float originalTrack=trackCenter(f.seek);
            for(int i=0;i<10;i++)f.state.update(f.bar);
            int[] playerAt=new int[2],barAt=new int[2];f.player.getLocationOnScreen(playerAt);f.bar.getLocationOnScreen(barAt);
            float seam=barAt[1]-4*f.bar.getResources().getDisplayMetrics().density;
            assertEquals(0,playerAt[1]);
            assertEquals("video ends at the track seam, not at the old 9:16 height",seam,playerAt[1]+f.player.getHeight()*f.player.getScaleY(),1.1f);
            assertEquals(seam,trackCenter(f.seek),1.1f);
            assertTrue("this fixture requires the track to move down",trackCenter(f.seek)>originalTrack);
            assertEquals(0f,statusScrim.getAlpha(),0f);assertEquals(1f,header.getAlpha(),0f);
            assertEquals(944,f.page.getHeight());assertEquals(944,f.next.getTop());
            float scale=f.player.getScaleY(),translation=f.player.getTranslationY();
            f.page.setTranslationY(-100);f.state.update(f.bar);
            assertEquals("scrolling the cell must not change its video crop",scale,f.player.getScaleY(),.001f);
            assertEquals(translation,f.player.getTranslationY(),1.1f);
            f.state.restore();assertEquals(.8f,statusScrim.getAlpha(),0f);
            assertEquals(1f,f.player.getScaleY(),0f);assertEquals(0f,f.player.getTranslationY(),0f);
        }
    }

    @Test public void squarePauseLayoutKeepsPreviewCaptionRailAndMountedDrawingInNativeCoordinates() {
        try(var f=new ReelsFixture()) {
            f.player.setLayoutParams(new FrameLayout.LayoutParams(-1,600));
            var left=new FrameLayout(f.activity.get());
            var caption=new FrameLayout(f.activity.get());
            var avatar=new View(f.activity.get());avatar.setBackgroundColor(android.graphics.Color.BLUE);
            caption.addView(avatar,new FrameLayout.LayoutParams(60,60));
            var captionParams=new FrameLayout.LayoutParams(500,80);captionParams.topMargin=270;
            left.addView(caption,captionParams);
            var preview=new View(f.activity.get());left.addView(preview,new FrameLayout.LayoutParams(500,250));
            f.overlay.addView(left,new FrameLayout.LayoutParams(500,360));
            var mounted=new com.facebook.litho.ComponentHost(f.activity.get());
            mounted.setBackgroundColor(android.graphics.Color.TRANSPARENT);f.page.addView(mounted,new FrameLayout.LayoutParams(-1,-1));
            var duration=new android.widget.TextView(f.activity.get());duration.setText("0:46 / 5:01");
            f.pause.addView(duration,new FrameLayout.LayoutParams(200,30));f.pause.setVisibility(View.VISIBLE);f.layout();
            for(int i=0;i<10;i++)f.state.update(f.bar);
            assertEquals(1f,f.player.getScaleY(),0f);assertEquals(0f,f.player.getTranslationY(),0f);
            for(View v:new View[]{f.overlay,left,caption,avatar,preview,f.rail,mounted}) {
                assertEquals("native drawing/controls must not be guessed to be a shade",0f,v.getTranslationY(),0f);
                assertEquals(1f,v.getScaleY(),0f);
            }
            var bitmap=android.graphics.Bitmap.createBitmap(600,1024,android.graphics.Bitmap.Config.ARGB_8888);
            f.root.draw(new android.graphics.Canvas(bitmap));
            int[] avatarAt=new int[2],rootAt=new int[2];avatar.getLocationOnScreen(avatarAt);f.root.getLocationOnScreen(rootAt);
            assertEquals("native avatar pixels must survive pause/letterbox layout",android.graphics.Color.BLUE,
                bitmap.getPixel(avatarAt[0]-rootAt[0]+30,avatarAt[1]-rootAt[1]+30));
            for(int y:new int[]{0,59})for(int x:new int[]{0,59})assertEquals("avatar edges remain visible",android.graphics.Color.BLUE,
                bitmap.getPixel(avatarAt[0]-rootAt[0]+x,avatarAt[1]-rootAt[1]+y));bitmap.recycle();
            assertTrue("retain native mounted-content clipping",caption.getClipChildren());
            assertTrue(left.getClipChildren());assertTrue(f.overlay.getClipChildren());
            assertEquals(944,f.page.getHeight());assertEquals(944,f.next.getTop());
        }
    }
    @Test public void expandedPortraitTimelineRestoresNativeOverlayOwnerAndDoesNotMoveItsChildren() {
        try(var f=new ReelsFixture()) {
            var metadata=new FrameLayout(f.activity.get());
            var params=new FrameLayout.LayoutParams(500,100,Gravity.BOTTOM|Gravity.LEFT);params.bottomMargin=100;
            var name=new android.widget.TextView(f.activity.get());name.setText("Creator");
            metadata.addView(name,new FrameLayout.LayoutParams(400,40));f.overlay.addView(metadata,params);f.layout();
            f.state.update(f.bar);assertEquals(0f,f.overlay.getTranslationY(),0f);
            var duration=new android.widget.TextView(f.activity.get());duration.setText("0:46");
            f.pause.addView(duration,new FrameLayout.LayoutParams(200,30));f.pause.setVisibility(View.VISIBLE);f.layout();
            for(int i=0;i<10;i++)f.state.update(f.bar);
            assertEquals("expanded timeline releases the native caption/rail owner",0f,f.overlay.getTranslationY(),0f);
            assertEquals(0f,metadata.getTranslationY(),0f);assertEquals(0f,name.getTranslationY(),0f);assertEquals(0f,f.rail.getTranslationY(),0f);
            assertTrue(metadata.getClipChildren());assertTrue(f.overlay.getClipChildren());
            duration.setVisibility(View.GONE);f.state.update(f.bar);assertEquals(0f,f.overlay.getTranslationY(),0f);
            f.player.setLayoutParams(new FrameLayout.LayoutParams(-1,600));f.layout();f.state.update(f.bar);
            assertEquals("a recycled player switching to square releases the portrait owner transform",0f,f.overlay.getTranslationY(),0f);
            assertEquals(1f,f.player.getScaleY(),0f);
            f.state.restore();assertEquals(0f,f.overlay.getTranslationY(),0f);
        }
    }

    @Test public void detachedDecoderDuringPauseResumeNeverFallsBackToFeedPadding() {
        try(var f=new ReelsFixture()) {
            for(int cycle=0;cycle<3;cycle++) {
                f.state.update(f.bar);
                f.player.setVisibility(View.GONE);f.state.update(f.bar);
                assertEquals("Reels native reserve must survive temporary decoder loss",56,f.pager.getPaddingBottom());
                assertEquals("do not apply feed padding during pause",0,f.list.getPaddingBottom());
                f.page.removeView(f.player);f.state.update(f.bar);
                assertEquals(56,f.pager.getPaddingBottom());assertEquals(0,f.list.getPaddingBottom());
                f.page.addView(f.player,0,new FrameLayout.LayoutParams(-1,-1));f.player.setVisibility(View.VISIBLE);f.layout();f.state.update(f.bar);
                assertEquals(56,f.pager.getPaddingBottom());assertEquals(0,f.list.getPaddingBottom());
                assertEquals(0f,f.overlay.getTranslationY(),0f);assertEquals(0f,f.rail.getTranslationY(),0f);
                assertEquals(944,f.page.getHeight());assertEquals(944,f.next.getTop());
            }
        }
    }
    @Test public void reelsRailClassifiesLoadingPageBeforeItsDecoderIsMounted() {
        try(var f=new ReelsFixture()) {
            f.page.removeView(f.player);f.state.update(f.bar);
            assertSame(f.list,NativeReelsViewport.findList(f.pager));
            assertEquals(56,f.pager.getPaddingBottom());assertEquals(0,f.list.getPaddingBottom());
            f.page.addView(f.player,0,new FrameLayout.LayoutParams(-1,-1));f.layout();f.state.update(f.bar);
            assertEquals(56,f.pager.getPaddingBottom());assertEquals(0,f.list.getPaddingBottom());
        }
    }

    @Test public void recognizedFullFrameBlackDrawablesAreSuppressedWithoutMovingHostsOrIcons() {
        try(var f=new ReelsFixture()) {
            f.player.setLayoutParams(new FrameLayout.LayoutParams(-1,820));
            var host=new com.facebook.litho.ComponentHost(f.activity.get());
            var shade=new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x55000000,0x00000000});
            var black=new android.graphics.drawable.ColorDrawable(0x33000000);
            var icon=new android.graphics.drawable.ColorDrawable(android.graphics.Color.WHITE);
            var colored=new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{android.graphics.Color.RED,android.graphics.Color.BLUE});
            for(var d:new android.graphics.drawable.Drawable[]{shade,black,icon,colored}){d.setBounds(0,0,600,820);host.mountedDrawables.add(d);}
            f.page.addView(host,new FrameLayout.LayoutParams(-1,-1));f.layout();
            int shadeAlpha=shade.getAlpha(),blackAlpha=black.getAlpha();
            for(int i=0;i<5;i++)f.state.update(f.bar);
            assertEquals(0,shade.getAlpha());assertEquals(0,black.getAlpha());
            assertEquals(255,icon.getAlpha());assertEquals(255,colored.getAlpha());
            assertEquals(new android.graphics.Rect(0,0,600,820),shade.getBounds());assertEquals(shade.getBounds(),black.getBounds());
            assertEquals(1f,host.getScaleY(),0f);assertEquals(0f,host.getTranslationY(),0f);
            f.state.restore();assertEquals(shadeAlpha,shade.getAlpha());assertEquals(blackAlpha,black.getAlpha());
        }
    }

    @Test public void homeFeedContainingAnInlineReelNeverGetsReelsClipping() {
        try(var f=new ReelsFixture()) {
            f.list.setId(android.R.id.list);
            assertNull(NativeReelsViewport.findList(f.pager));
            f.state.update(f.bar);f.layout();f.state.update(f.bar);
            assertNull(f.list.getClipBounds());assertNull(f.pager.getClipBounds());
            assertEquals(0,f.pager.getPaddingBottom());assertEquals(80,f.list.getPaddingBottom());
            assertEquals(1f,f.player.getScaleY(),0f);
        }
    }
    @Test public void cachedReelsListReusedAsHomeFeedReleasesBlackFooterClip() {
        try(var f=new ReelsFixture()) {
            f.state.update(f.bar);assertNotNull(f.list.getClipBounds());
            f.list.setId(android.R.id.list);f.state.update(f.bar);
            assertNull(f.list.getClipBounds());assertNull(f.pager.getClipBounds());
            assertEquals(80,f.list.getPaddingBottom());assertEquals(1f,f.player.getScaleY(),0f);
        }
    }
    @Test public void pausedTimeRowStaysEightDpAboveTrackAndRestoresWithoutMovingCaption() {
        try(var f=new ReelsFixture()) {
            var row=new FrameLayout(f.activity.get());
            for(int i=0;i<3;i++) {
                var text=new android.widget.TextView(f.activity.get());text.setText(i==0?"0:16":i==1?"/":"1:14");
                var lp=new FrameLayout.LayoutParams(50,30);lp.leftMargin=10+i*50;row.addView(text,lp);
            }
            var lp=new FrameLayout.LayoutParams(180,60);lp.topMargin=750;f.tab.addView(row,lp);
            f.pause.setVisibility(View.VISIBLE);f.layout();
            for(int i=0;i<8;i++)f.state.update(f.bar);
            int[] textAt=new int[2];row.getChildAt(0).getLocationOnScreen(textAt);
            assertEquals(8*f.bar.getResources().getDisplayMetrics().density,trackCenter(f.seek)-textAt[1]-30,1.1f);
            assertEquals(0f,f.overlay.getTranslationY(),0f);
            f.pause.setVisibility(View.GONE);f.state.update(f.bar);assertEquals(0f,row.getTranslationY(),0f);
        }
    }
    @Test public void wrappedHeaderShadeIsRemovedRatherThanExtendedOverTheVideo() {
        try(var f=new ReelsFixture()) {
            var host=new com.facebook.litho.ComponentHost(f.activity.get());
            var shade=new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x55000000,0x00000000});
            shade.setBounds(0,0,600,160);var wrapped=new X.MatrixShade(shade);wrapped.setBounds(0,0,600,160);
            var icon=new android.graphics.drawable.ColorDrawable(android.graphics.Color.WHITE);icon.setBounds(0,0,80,80);
            host.mountedDrawables.add(wrapped);host.mountedDrawables.add(icon);
            f.tab.addView(host,new FrameLayout.LayoutParams(-1,160));f.layout();
            for(int i=0;i<8;i++)f.state.update(f.bar);
            assertEquals(0,shade.getAlpha());assertEquals(255,icon.getAlpha());
            assertEquals(new android.graphics.Rect(0,0,600,160),wrapped.getBounds());assertEquals(wrapped.getBounds(),shade.getBounds());
            assertEquals(0f,host.getTranslationY(),0f);assertEquals(1f,host.getScaleY(),0f);
            var pixels=android.graphics.Bitmap.createBitmap(600,220,android.graphics.Bitmap.Config.ARGB_8888);
            var canvas=new android.graphics.Canvas(pixels);canvas.drawColor(android.graphics.Color.WHITE);canvas.translate(0,24);wrapped.draw(canvas);
            assertEquals("status and video receive the same undimmed pixels",pixels.getPixel(300,10),pixels.getPixel(300,50));pixels.recycle();
            f.state.restore();assertEquals(255,shade.getAlpha());
        }
    }
    @Test public void wrappedSolidGradientDimmerCanBeRemovedWithoutTouchingItsNonIdentityMatrix() {
        try(var f=new ReelsFixture()) {
            var host=new com.facebook.litho.ComponentHost(f.activity.get());
            var shade=new android.graphics.drawable.GradientDrawable();shade.setColor(0x33000000);shade.setBounds(0,0,600,944);
            var wrapped=new X.MatrixShade(shade);wrapped.setBounds(0,0,600,944);wrapped.A01=new android.graphics.Matrix();wrapped.A01.setScale(2,2);
            var nativeMatrix=new android.graphics.Matrix(wrapped.A01);
            host.mountedDrawables.add(wrapped);f.page.addView(host,new FrameLayout.LayoutParams(-1,-1));f.layout();
            for(int i=0;i<8;i++)f.state.update(f.bar);
            assertEquals(0,shade.getAlpha());assertEquals(nativeMatrix,wrapped.A01);
            assertEquals(new android.graphics.Rect(0,0,600,944),wrapped.getBounds());
            f.state.restore();assertEquals(255,shade.getAlpha());
        }
    }
    @Test public void nativeViewBackgroundAndForegroundDimNeitherVideoNorStatusAndRestoreNativeAlpha() {
        try(var f=new ReelsFixture()) {
            var host=new FrameLayout(f.activity.get());
            var bg=new android.graphics.drawable.GradientDrawable();bg.setColor(0x55000000);
            var fg=new android.graphics.drawable.ColorDrawable(0x33000000);
            host.setBackground(bg);host.setForeground(fg);f.page.addView(host,new FrameLayout.LayoutParams(-1,-1));f.layout();
            int bgAlpha=bg.getAlpha(),fgAlpha=fg.getAlpha();
            var pixels=android.graphics.Bitmap.createBitmap(600,1024,android.graphics.Bitmap.Config.ARGB_8888);var canvas=new android.graphics.Canvas(pixels);
            canvas.drawColor(android.graphics.Color.WHITE);canvas.save();canvas.translate(0,24);host.draw(canvas);canvas.restore();
            assertNotEquals("fixture reproduces the original status/video brightness boundary",pixels.getPixel(300,10),pixels.getPixel(300,50));
            for(int i=0;i<8;i++)f.state.update(f.bar);
            canvas.drawColor(android.graphics.Color.WHITE);canvas.save();canvas.translate(0,24);host.draw(canvas);canvas.restore();
            assertEquals(pixels.getPixel(300,10),pixels.getPixel(300,50));assertEquals(1f,host.getAlpha(),0f);pixels.recycle();
            fg.setAlpha(70);int animatedAlpha=fg.getAlpha();f.state.update(f.bar);assertEquals(0,fg.getAlpha());
            f.state.restore();assertEquals(bgAlpha,bg.getAlpha());assertEquals(animatedAlpha,fg.getAlpha());assertTrue(fgAlpha>0);
            fg.setAlpha(255);assertEquals("native base color must not be rewritten",fgAlpha,fg.getAlpha());
        }
    }
    @Test public void buttonCirclesOpaqueBlackBasesAndColoredShadesRemainNative() {
        try(var f=new ReelsFixture()) {
            var host=new com.facebook.litho.ComponentHost(f.activity.get());
            var circle=new android.graphics.drawable.GradientDrawable();circle.setColor(0x66000000);circle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            var opaque=new android.graphics.drawable.GradientDrawable();opaque.setColor(android.graphics.Color.BLACK);
            var colored=new android.graphics.drawable.GradientDrawable();colored.setColor(0x55333333);
            for(var d:new android.graphics.drawable.Drawable[]{circle,opaque,colored}){d.setBounds(0,0,600,944);host.mountedDrawables.add(d);}
            f.page.addView(host,new FrameLayout.LayoutParams(-1,-1));f.layout();f.state.update(f.bar);
            assertEquals(255,circle.getAlpha());assertEquals(255,opaque.getAlpha());assertEquals(255,colored.getAlpha());
        }
    }

    @Test public void observedPairedShapeHeaderBackgroundsBecomeTransparentWithoutDarkeningStatus() {
        try(var f=new ReelsFixture()) {
            var header=new com.facebook.litho.ComponentHost(f.activity.get());
            var first=new com.facebook.litho.ComponentHost(f.activity.get());
            var second=new com.facebook.litho.ComponentHost(f.activity.get());
            var a=new android.graphics.drawable.ShapeDrawable(new android.graphics.drawable.shapes.RectShape());a.getPaint().setColor(0x55000000);
            var b=new android.graphics.drawable.ShapeDrawable(new android.graphics.drawable.shapes.RectShape());
            b.getPaint().setShader(new android.graphics.LinearGradient(0,0,0,100,0x55000000,0,android.graphics.Shader.TileMode.CLAMP));
            first.setBackground(a);second.setBackground(b);header.addView(first,new FrameLayout.LayoutParams(-1,50));
            var lp=new FrameLayout.LayoutParams(-1,100);lp.topMargin=50;header.addView(second,lp);
            var icon=new View(f.activity.get());icon.setBackgroundColor(android.graphics.Color.BLUE);header.addView(icon,new FrameLayout.LayoutParams(20,20));
            f.tab.addView(header,new FrameLayout.LayoutParams(-1,120));f.layout();
            var pixels=android.graphics.Bitmap.createBitmap(600,200,android.graphics.Bitmap.Config.ARGB_8888);var c=new android.graphics.Canvas(pixels);
            c.drawColor(android.graphics.Color.WHITE);c.save();c.translate(0,24);header.draw(c);c.restore();
            assertNotEquals(pixels.getPixel(300,10),pixels.getPixel(300,40));
            for(int i=0;i<8;i++)f.state.update(f.bar);
            assertEquals(0,a.getAlpha());assertEquals("fade starts BELOW inset and must also go",0,b.getAlpha());
            c.drawColor(android.graphics.Color.WHITE);c.save();c.translate(0,24);header.draw(c);c.restore();
            assertEquals(pixels.getPixel(300,10),pixels.getPixel(300,40));assertEquals(pixels.getPixel(300,10),pixels.getPixel(300,100));
            assertEquals(android.graphics.Color.BLUE,pixels.getPixel(5,30));assertEquals(1f,header.getAlpha(),0f);pixels.recycle();
            f.state.restore();assertEquals(255,a.getAlpha());assertEquals(255,b.getAlpha());
        }
    }
    @Test public void unrelatedShapeBackgroundAndFooterFadeAreNotRemoved() {
        try(var f=new ReelsFixture()) {
            var footer=new com.facebook.litho.ComponentHost(f.activity.get());
            var shade=new android.graphics.drawable.ShapeDrawable(new android.graphics.drawable.shapes.RectShape());shade.getPaint().setColor(0x55000000);
            footer.setBackground(shade);f.page.addView(footer,new FrameLayout.LayoutParams(-1,100,Gravity.BOTTOM));
            f.layout();f.state.update(f.bar);assertEquals(255,shade.getAlpha());
        }
    }
    @Test public void captionColumnIncludingOverflowClearsSeamWhileRailAndPlayerStayNative() {
        try(var f=new ReelsFixture()) {
            var caption=new FrameLayout(f.activity.get());caption.setBackgroundColor(android.graphics.Color.GREEN);
            var overflowing=new View(f.activity.get());overflowing.setBackgroundColor(android.graphics.Color.BLUE);
            var inner=new FrameLayout.LayoutParams(-1,200);inner.topMargin=10;caption.addView(overflowing,inner);
            f.overlay.addView(caption,new FrameLayout.LayoutParams(500,180,Gravity.BOTTOM));f.layout();
            for(int i=0;i<12;i++)f.state.update(f.bar);
            int[] at=new int[2],barAt=new int[2];overflowing.getLocationOnScreen(at);f.bar.getLocationOnScreen(barAt);
            assertTrue(at[1]+overflowing.getHeight()<=barAt[1]-12*f.bar.getResources().getDisplayMetrics().density+1);
            float shift=caption.getTranslationY();assertTrue(shift<0);
            for(int i=0;i<12;i++)f.state.update(f.bar);assertEquals(shift,caption.getTranslationY(),.01f);
            assertEquals(0f,f.rail.getTranslationY(),0f);assertEquals(0f,f.overlay.getTranslationY(),0f);
            f.state.restore();assertEquals(0f,caption.getTranslationY(),0f);
        }
    }

    @Test public void reelsTopFillIsVideoOnlyAndRestoresOnLeavingTheReelsTab() {
        try(var f=new ReelsFixture()) {
            f.state.update(f.bar);float scale=f.player.getScaleY();
            assertTrue("video reaches into status inset",scale>1f);
            for(int i=0;i<10;i++)f.state.update(f.bar);
            assertEquals("no accumulated crop/scale",scale,f.player.getScaleY(),0.001f);
            assertEquals(0f,f.page.getTranslationY(),0f);assertEquals(0f,f.list.getTranslationY(),0f);
            f.tab.setVisibility(View.GONE);f.state.update(f.bar);
            assertEquals(1f,f.player.getScaleX(),0f);assertEquals(1f,f.player.getScaleY(),0f);
            assertEquals(0f,f.player.getTranslationY(),0f);assertNull(f.list.getClipBounds());
            assertTrue(f.list.getClipChildren());assertTrue(f.list.getClipToPadding());
        }
        assertEquals(1f,NativeReelsViewport.topFillFactor(1000,600,24,24),0f);
        assertEquals(1f,NativeReelsViewport.topFillFactor(600,1000,300,24),0f);
        assertEquals(1.024f,NativeReelsViewport.topFillFactor(600,1000,24,24),0.0001f);
    }

    @Test public void reelsPageExtendsThroughNativeFooterReserveAndRestoresItsInsets() {
        for (int mode = 0; mode < 3; mode++) {
            try (var activity = Robolectric.buildActivity(Activity.class).setup().visible()) {
                FrameLayout root = new FrameLayout(activity.get());
                androidx.viewpager.widget.ViewPager pager = new androidx.viewpager.widget.ViewPager(activity.get());
                FrameLayout page = new FrameLayout(activity.get());
                FrameLayout content = new FrameLayout(activity.get());
                FrameLayout videoItem = new FrameLayout(activity.get());
                videoItem.addView(new SurfaceView(activity.get()), new FrameLayout.LayoutParams(-1, -1));
                FrameLayout overlay = new FrameLayout(activity.get());
                overlay.addView(new View(activity.get()), new FrameLayout.LayoutParams(60, 350, Gravity.RIGHT));
                videoItem.addView(overlay, new FrameLayout.LayoutParams(-1, 400, Gravity.BOTTOM));
                content.addView(videoItem, new FrameLayout.LayoutParams(-1, -1));
                FrameLayout.LayoutParams inset = new FrameLayout.LayoutParams(-1, mode == 2 ? 920 : -1);
                if (mode == 0) inset.bottomMargin = 80;
                if (mode == 1) page.setPadding(0, 0, 0, 80);
                page.addView(content, inset);
                pager.addView(page, new FrameLayout.LayoutParams(-1, -1));
                root.addView(pager, new FrameLayout.LayoutParams(-1, -1));
                View bar = new View(activity.get());
                root.addView(bar, new FrameLayout.LayoutParams(-1, 80, Gravity.BOTTOM));
                activity.get().setContentView(root);
                int width = View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY);
                int height = View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY);
                root.measure(width, height); root.layout(0, 0, 600, 1000);
                assertEquals(920, content.getHeight());
                NativeGlassViewport state = new NativeGlassViewport();
                state.update(bar);
                root.measure(width, height); root.layout(0, 0, 600, 1000);
                state.update(bar);
                assertEquals(0, inset.bottomMargin);
                assertEquals(0, page.getPaddingBottom());
                assertEquals(1000, content.getHeight());
                // Facebook can reapply its native reserve when changing tabs.
                if (mode == 0) inset.bottomMargin = 80;
                if (mode == 1) page.setPadding(0, 0, 0, 80);
                if (mode == 2) inset.height = 920;
                state.update(bar);
                assertEquals(0, inset.bottomMargin);
                assertEquals(0, page.getPaddingBottom());
                state.restore();
                assertEquals(mode == 0 ? 80 : 0, inset.bottomMargin);
                assertEquals(mode == 1 ? 80 : 0, page.getPaddingBottom());
                assertEquals(mode == 2 ? 920 : -1, inset.height);
            }
        }
    }
    @Test public void reelsCaptionAndActionsClearGlassWithoutMovingVideoOrAccumulatingOffsets() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup().visible()) {
            FrameLayout root = new FrameLayout(activity.get());
            androidx.viewpager.widget.ViewPager pager = new androidx.viewpager.widget.ViewPager(activity.get());
            FrameLayout item = new FrameLayout(activity.get());
            FrameLayout video = new FrameLayout(activity.get());
            video.addView(new SurfaceView(activity.get()), new FrameLayout.LayoutParams(-1, -1));
            item.addView(video, new FrameLayout.LayoutParams(-1, -1));
            FrameLayout overlay = new FrameLayout(activity.get());
            overlay.addView(new View(activity.get()), new FrameLayout.LayoutParams(60, 350, Gravity.RIGHT));
            FrameLayout.LayoutParams lower = new FrameLayout.LayoutParams(-1, 400, Gravity.BOTTOM);
            item.addView(overlay, lower);
            pager.addView(item, new FrameLayout.LayoutParams(-1, -1));
            View bar = new View(activity.get());
            root.addView(pager, new FrameLayout.LayoutParams(-1, -1));
            root.addView(bar, new FrameLayout.LayoutParams(-1, 80, Gravity.BOTTOM));
            activity.get().setContentView(root);
            root.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 600, 1000);
            NativeGlassViewport state = new NativeGlassViewport();
            for (int i = 0; i < 10; i++) state.update(bar);
            int[] location = new int[2]; overlay.getLocationOnScreen(location);
            int[] barLocation = new int[2]; bar.getLocationOnScreen(barLocation);
            assertTrue(location[1] + overlay.getHeight() <= barLocation[1] - 8);
            float translation = overlay.getTranslationY();
            assertTrue(translation < 0);
            assertEquals(0f, video.getTranslationY(), 0f);
            assertEquals(1000, video.getHeight());
            state.update(bar);
            assertEquals(translation, overlay.getTranslationY(), 0f);
            item.setVisibility(View.GONE);
            state.update(bar);
            assertEquals(0f, overlay.getTranslationY(), 0f);
            item.setVisibility(View.VISIBLE);
            state.update(bar);
            assertTrue(overlay.getTranslationY() < 0);
            state.restore();
            assertEquals(0f, overlay.getTranslationY(), 0f);
        }
    }
    @Test public void pageFillsBehindPillAndLastItemReserveMovesToScrollingContentWithoutAccumulation() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup().visible()) {
            FrameLayout root = new FrameLayout(activity.get());
            androidx.viewpager.widget.ViewPager pager = new androidx.viewpager.widget.ViewPager(activity.get());
            ScrollView list = new ScrollView(activity.get());
            list.setPadding(2, 3, 4, 5);
            list.setClipToPadding(true);
            pager.setPadding(0, 11, 0, 56);
            pager.addView(list, new FrameLayout.LayoutParams(-1, -1));
            View bar = new View(activity.get());
            root.addView(pager, new FrameLayout.LayoutParams(-1, -1));
            root.addView(bar, new FrameLayout.LayoutParams(-1, 80, Gravity.BOTTOM));
            activity.get().setContentView(root);
            root.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 600, 1000);
            NativeGlassViewport state = new NativeGlassViewport();
            for (int i = 0; i < 10; i++) state.update(bar);
            assertEquals(0, pager.getPaddingBottom());
            assertEquals(11, pager.getPaddingTop());
            assertEquals(85, list.getPaddingBottom());
            assertFalse(list.getClipToPadding());
            state.restore();
            assertEquals(56, pager.getPaddingBottom());
            assertEquals(5, list.getPaddingBottom());
            assertTrue(list.getClipToPadding());
        }
    }
}
