/* Copyright 2026 Ruslin contributors. */
package app.hushmessenger.extension.navigation;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.concurrent.ConcurrentHashMap;
import android.util.SparseArray;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** Messenger's clickable ImageViews can be empty hit targets; Litho mounts glyphs separately. */
public final class NativeTabArtwork {
    private NativeTabArtwork() { }
    private static final ConcurrentHashMap<Class<?>, Field[]> FIELDS = new ConcurrentHashMap<>();

    private static Field[] fields(Class<?> type) {
        return FIELDS.computeIfAbsent(type, key -> {
            ArrayList<Field> result = new ArrayList<>();
            for(Class<?> c=key;c!=null && !c.getName().startsWith("android.") && c!=Object.class;c=c.getSuperclass()) {
                for(Field f:c.getDeclaredFields()) {
                    if(Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    try { f.setAccessible(true);result.add(f); } catch(RuntimeException ignored) { }
                }
            }
            return result.toArray(new Field[0]);
        });
    }

    /** Inspect only host mount stores -> array/list entries -> mounted content.
     * No field names or obfuscated types, no traversal through app/session object graphs.
     * 584's ComponentHost uses a sparse store containing Object[] mount items.
     */
    public static List<Drawable> mountedDrawables(ViewGroup host) {
        ArrayList<Drawable> result = new ArrayList<>();
        Set<Drawable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for(Field field:fields(host.getClass())) {
            try {
                Object store=field.get(host);
                if(store==null || store instanceof View || store instanceof android.content.Context || store instanceof Drawable) continue;
                if(store instanceof Object[] || store instanceof Iterable || store instanceof SparseArray) {
                    collectEntries(store,host,result,seen);
                } else {
                    // Only arrays in a sparse mount store. Never recursively inspect its values.
                    for(Field array:fields(store.getClass())) if(array.getType()==Object[].class)
                        collectEntries(array.get(store),host,result,seen);
                }
            } catch(ReflectiveOperationException | RuntimeException ignored) { }
        }
        return result;
    }

    private static void collectEntries(Object entries, View host, List<Drawable> result, Set<Drawable> seen) {
        int count=0;
        if(entries instanceof Object[]) {
            for(Object entry:(Object[])entries) {if(count++>=512)break;collectItem(entry,host,result,seen);}
        } else if(entries instanceof SparseArray) {
            SparseArray<?> sparse=(SparseArray<?>)entries;
            for(int i=0;i<Math.min(512,sparse.size());i++)collectItem(sparse.valueAt(i),host,result,seen);
        } else if(entries instanceof Iterable) {
            for(Object entry:(Iterable<?>)entries) {if(count++>=512)break;collectItem(entry,host,result,seen);}
        }
    }

    private static void collectItem(Object item, View host, List<Drawable> result, Set<Drawable> seen) {
        if(item==null || item instanceof View) return;
        if(item instanceof Drawable) { add((Drawable)item,host,result,seen);return; }
        for(Field field:fields(item.getClass())) {
            if(field.getType()!=Object.class && !Drawable.class.isAssignableFrom(field.getType())) continue;
            try {Object value=field.get(item);if(value instanceof Drawable)add((Drawable)value,host,result,seen);}
            catch(ReflectiveOperationException | RuntimeException ignored) { }
        }
    }

    private static void add(Drawable drawable, View host, List<Drawable> result, Set<Drawable> seen) {
        if(drawable.getCallback()==host && drawable.isVisible() && seen.add(drawable))result.add(drawable);
    }

    public static Drawable drawable(View view, List<Drawable> mounted) {
        Drawable own=drawable(view);
        Drawable best=null;
        float bestScore=-Float.MAX_VALUE;
        float density=view.getResources().getDisplayMetrics().density;
        for(Drawable outer:mounted) {
            Rect bounds=outer.getBounds();
            if(!bounds.contains(view.getLeft()+view.getWidth()/2,bounds.centerY())
                || bounds.centerY()<view.getTop() || bounds.centerY()>=view.getBottom()
                || bounds.width()<8*density || bounds.height()<8*density
                || bounds.width()>64*density || bounds.height()>64*density)continue;
            try {
                // Litho's image wrapper owns placement/matrix; its current drawable
                // is the original glyph. Snapshot that glyph at local bounds.
                Drawable glyph=outer.getCurrent();
                if(glyph==null || glyph==outer)continue; // Exclude text/background mount drawables.
                float dx=bounds.exactCenterX()-(view.getLeft()+view.getWidth()/2f);
                float dy=bounds.exactCenterY()-(view.getTop()+view.getHeight()/2f);
                float score=bounds.width()*bounds.height()-dx*dx-dy*dy;
                if(score>bestScore){bestScore=score;best=glyph;}
            } catch(RuntimeException ignored) { }
        }
        // A hit target may own a transparent placeholder; a positioned native
        // image mount is stronger evidence of the visible tab artwork.
        return best!=null ? best : own;
    }

    public static Drawable drawable(View view) {
        if (view instanceof ImageView) return ((ImageView) view).getDrawable();
        Drawable fallback = null;
        for (Class<?> type = view.getClass(); type != null && type != View.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (!Drawable.class.isAssignableFrom(field.getType()) || Modifier.isStatic(field.getModifiers())) continue;
                try {
                    field.setAccessible(true);
                    Drawable candidate = (Drawable) field.get(view);
                    if (candidate == null || candidate == view.getBackground() || candidate == view.getForeground()) continue;
                    if (candidate.getCallback() == view) return candidate;
                    if (fallback == null && candidate.getIntrinsicWidth() > 0 && candidate.getIntrinsicHeight() > 0) fallback = candidate;
                } catch (ReflectiveOperationException | RuntimeException ignored) { }
            }
        }
        return fallback;
    }

    public static Bitmap snapshot(Drawable drawable, int fallbackSize) {
        // Drawing a mounted Litho glyph must not invalidate/re-layout its owner.
        // Prefer isolated state; some custom glyphs cannot be cloned, so suppress
        // only their callback during this synchronous UI-thread snapshot.
        Drawable image = drawable;
        Drawable.ConstantState state = drawable.getConstantState();
        if (state != null) {
            Drawable copy = state.newDrawable();
            if (copy != drawable) {
                image = copy.mutate();
                image.setState(drawable.getState());
                image.setLevel(drawable.getLevel());
                image.setLayoutDirection(drawable.getLayoutDirection());
            }
        }
        int width = image.getIntrinsicWidth();
        int height = image.getIntrinsicHeight();
        if (width <= 0) width = Math.max(1, fallbackSize);
        if (height <= 0) height = Math.max(1, fallbackSize);
        width = Math.min(width, 256);
        height = Math.min(height, 256);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Rect bounds = image.copyBounds();
        int alpha = image.getAlpha();
        Drawable.Callback callback = image.getCallback();
        image.setCallback(null);
        try {
            image.setAlpha(255);
            image.setBounds(0, 0, width, height);
            image.draw(new Canvas(bitmap));
        } catch (RuntimeException error) {
            bitmap.recycle();
            throw error;
        } finally {
            image.setBounds(bounds);
            image.setAlpha(alpha);
            image.setCallback(callback);
        }
        return bitmap;
    }

    /** Custom ImageViews may draw their glyph in onDraw while getDrawable() is null. */
    public static Bitmap capture(View view, int fallbackSize) {
        return capture(view,drawable(view),fallbackSize);
    }

    public static Bitmap capture(View view, Drawable glyph, int fallbackSize) {
        if (glyph != null) {
            Bitmap bitmap = snapshot(glyph, fallbackSize);
            if (hasInk(bitmap)) return bitmap;
            bitmap.recycle();
        }
        if (view.getWidth() <= 0 || view.getHeight() <= 0) return null;
        Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        float alpha = view.getAlpha();
        Drawable background = view.getBackground();
        Drawable foreground = view.getForeground();
        ArrayList<View> labels = new ArrayList<>();
        ArrayList<Float> labelAlphas = new ArrayList<>();
        hideLabels(view, labels, labelAlphas);
        try {
            view.setAlpha(1f);
            view.setBackground(null);
            view.setForeground(null);
            view.draw(new Canvas(bitmap));
        } finally {
            view.setBackground(background);
            view.setForeground(foreground);
            view.setAlpha(alpha);
            for (int i=0;i<labels.size();i++) labels.get(i).setAlpha(labelAlphas.get(i));
        }
        if (hasInk(bitmap)) return bitmap;
        bitmap.recycle();
        return null; // Don't cache a transparent placeholder before the native icon is ready.
    }

    private static void hideLabels(View view, ArrayList<View> labels, ArrayList<Float> alphas) {
        if (view instanceof TextView) {
            labels.add(view); alphas.add(view.getAlpha()); view.setAlpha(0f);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)view;
            for (int i=0;i<group.getChildCount();i++) hideLabels(group.getChildAt(i),labels,alphas);
        }
    }

    public static boolean hasInk(Bitmap bitmap) {
        int[] row = new int[bitmap.getWidth()];
        for (int y=0;y<bitmap.getHeight();y++) {
            bitmap.getPixels(row,0,row.length,0,y,row.length,1);
            for (int color : row) if ((color >>> 24)>16) return true;
        }
        return false;
    }

    /** Compose keeps the same texture/layer when Litho remounts identical artwork. */
    public static Bitmap reuseUnchanged(Bitmap previous, Bitmap candidate) {
        if (previous != null && !previous.isRecycled() && previous != candidate
                && previous.sameAs(candidate)) {
            candidate.recycle();
            return previous;
        }
        return candidate;
    }

    public static Bitmap outlineForTab(Bitmap filled, int index, int count, Bitmap previous) {
        if (count == 4 && index >= 0 && index < 3 && previous != null && !previous.isRecycled()
                && previous.getWidth() == filled.getWidth() && previous.getHeight() == filled.getHeight()
                && matchingInkFrame(inkBounds(previous),inkBounds(filled))) return previous;
        return outlineForTab(filled, index, count);
    }

    private static boolean matchingInkFrame(Rect a, Rect b) {
        // Rasterizing a vector stroke can quantize an extreme by one pixel.
        return Math.abs(a.left-b.left)<=1 && Math.abs(a.top-b.top)<=1
            && Math.abs(a.right-b.right)<=1 && Math.abs(a.bottom-b.bottom)<=1;
    }

    /** Dedicated outlines for the verified 584.1 row: Chats, People, Notifications, Menu.
     * Both passes share canvas aspect, visible bounds and center. An independently
     * padded square would change ContentScale.Fit when crossing the moving lens.
     * Unknown layouts keep native glyphs. Filled artwork is never modified.
     */
    public static Bitmap outlineForTab(Bitmap filled, int index, int count) {
        if(count!=4 || index<0 || index>=3)return filled;
        android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        paint.setColor(android.graphics.Color.WHITE);paint.setStyle(android.graphics.Paint.Style.STROKE);
        paint.setStrokeWidth(1.75f);paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
        android.graphics.Path path=new android.graphics.Path();
        android.graphics.Path geometry=new android.graphics.Path();
        if(index==0) {
            path.moveTo(21,11.3f);path.cubicTo(21,16.3f,17.1f,20,11.8f,20);
            path.cubicTo(10,20,8.3f,19.6f,6.8f,18.8f);path.lineTo(3,20.1f);path.lineTo(4.2f,16.4f);
            path.cubicTo(3.1f,15,2.5f,13.3f,2.5f,11.3f);path.cubicTo(2.5f,6.3f,6.5f,2.7f,11.8f,2.7f);
            path.cubicTo(17.1f,2.7f,21,6.3f,21,11.3f);path.close();geometry.addPath(path);
        } else if(index==1) {
            geometry.addCircle(8.6f,6.9f,3.1f,android.graphics.Path.Direction.CW);
            path.moveTo(15.4f,4.1f);path.cubicTo(19.8f,3.6f,20.3f,10.5f,15.8f,10.7f);geometry.addPath(path);
            path.reset();path.moveTo(2.3f,21);path.lineTo(2.3f,18.7f);
            path.cubicTo(2.3f,15.6f,4.8f,13.5f,8.6f,13.5f);path.cubicTo(12.4f,13.5f,14.9f,15.6f,14.9f,18.7f);
            path.lineTo(14.9f,21);path.close();geometry.addPath(path);
            path.reset();path.moveTo(16.2f,13.7f);path.cubicTo(19.5f,14,21.6f,16,21.6f,18.9f);
            path.lineTo(21.6f,21);path.lineTo(18,21);geometry.addPath(path);
        } else {
            path.moveTo(4,17.8f);path.cubicTo(5.6f,15.9f,6,14,6,10.1f);
            path.cubicTo(6,6.7f,8.2f,4.4f,12,4.4f);path.cubicTo(15.8f,4.4f,18,6.7f,18,10.1f);
            path.cubicTo(18,14,18.4f,15.9f,20,17.8f);path.close();geometry.addPath(path);
            path.reset();path.moveTo(10.4f,4.4f);path.lineTo(10.4f,3.5f);
            path.cubicTo(10.4f,1.4f,13.6f,1.4f,13.6f,3.5f);path.lineTo(13.6f,4.4f);geometry.addPath(path);
            path.reset();path.moveTo(9.8f,20.3f);path.cubicTo(10.6f,22,13.4f,22,14.2f,20.3f);geometry.addPath(path);
        }
        // Transform vector stroke geometry before rasterization: no second
        // bitmap scaling pass that can blur/shift a thin outline at the seam.
        android.graphics.Path ink=new android.graphics.Path();
        paint.getFillPath(geometry,ink);
        android.graphics.RectF source=new android.graphics.RectF();ink.computeBounds(source,true);
        Rect target=inkBounds(filled);
        if(source.isEmpty() || target.isEmpty())return filled;
        android.graphics.Matrix matrix=new android.graphics.Matrix();
        matrix.setRectToRect(source,new android.graphics.RectF(target),android.graphics.Matrix.ScaleToFit.FILL);
        ink.transform(matrix);
        Bitmap aligned=Bitmap.createBitmap(filled.getWidth(),filled.getHeight(),Bitmap.Config.ARGB_8888);
        paint.setStyle(android.graphics.Paint.Style.FILL);
        new Canvas(aligned).drawPath(ink,paint);
        return aligned;
    }

    private static Rect inkBounds(Bitmap image) {
        int width=image.getWidth(),height=image.getHeight();
        int left=width,top=height,right=-1,bottom=-1;
        int[] pixels=new int[width*height];
        image.getPixels(pixels,0,width,0,0,width,height);
        for(int y=0;y<height;y++)for(int x=0;x<width;x++)if((pixels[y*width+x]>>>24)>16) {
            left=Math.min(left,x);top=Math.min(top,y);right=Math.max(right,x);bottom=Math.max(bottom,y);
        }
        return right<left ? new Rect() : new Rect(left,top,right+1,bottom+1);
    }
}
