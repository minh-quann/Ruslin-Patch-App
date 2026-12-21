package app.buwin.glass;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.view.View;

/** Rounded liquid lens over an explicit image source. All settings are in dp except dispersion. */
public final class LiquidGlass extends View {
    public enum Control {
        CORNER("Bo góc", 26, 64),
        BLUR("Bán kính làm mờ", 5, 24),
        HEIGHT("Chiều cao vùng khúc xạ", 16, 48),
        AMOUNT("Độ khúc xạ", 22, 64),
        DISPERSION("Tán sắc màu", 12, 100);

        public final String label;
        public final int initial, max;
        Control(String label, int initial, int max) {
            this.label = label;
            this.initial = initial;
            this.max = max;
        }
    }

    private final SharedPreferences settings;
    private final Paint backdropPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint refractionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix transform = new Matrix();
    private final Path outline = new Path();
    private final RuntimeShader lens, dispersedLens, highlight;
    private final RenderNode backdropNode;
    private Bitmap bitmap;
    private BitmapShader sampler;
    private int width, height, displayWidth, displayHeight;
    private int regionLeft,regionTop;
    private boolean preview;
    private View backdropAnchor;
    private int nativeCorner = -1, nativeBlur = -1;
    private Integer tint;
    private int edgeAlpha = 170;
    private final int[] location = new int[2];
    private final int[] anchorLocation = new int[2];
    private final float[] effect = new float[7];

    public LiquidGlass(Context context) {
        super(context);
        settings = preferences(context);
        RuntimeShader[] shaders = android.os.Build.VERSION.SDK_INT >= 33 ? createShaders() : null;
        lens = shaders == null ? null : shaders[0];
        dispersedLens = shaders == null ? null : shaders[1];
        highlight = shaders == null ? null : shaders[2];
        backdropNode = lens == null ? null : new RenderNode("Ruslin Kyant backdrop");
        edgePaint.setStyle(Paint.Style.STROKE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private static RuntimeShader[] createShaders() {
        try {
            return new RuntimeShader[]{new RuntimeShader(KyantLensShaders.LENS),
                new RuntimeShader(KyantLensShaders.DISPERSION), new RuntimeShader(KyantLensShaders.HIGHLIGHT)};
        } catch (IllegalArgumentException error) {
            android.util.Log.e("RuslinGlass", "Cannot compile Kyant liquid lens", error);
            return null;
        }
    }

    public static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("buwin_liquid_glass", Context.MODE_MULTI_PROCESS);
    }

    public static boolean refractionEnabled(Context context) {
        return preferences(context).getBoolean("refraction_enabled", false);
    }

    public void setBackdropAnchor(View anchor) {
        backdropAnchor = anchor;
    }

    public void setAppearance(int cornerDp, int blurPx) {
        nativeCorner = Math.max(0, Math.min(56, cornerDp));
        nativeBlur = Math.max(0, Math.min(100, blurPx));
        invalidate();
    }

    public void setTint(int color) {
        tint = color;
        invalidate();
    }

    public void setEdgeAlpha(int alpha) {
        edgeAlpha = Math.max(0, Math.min(255, alpha));
        invalidate();
    }

    public boolean available() { return lens != null; }

    public void backdrop(Bitmap frame, int width, int height, int displayWidth, int displayHeight, boolean preview) {
        regionLeft=regionTop=0;
        if (frame != bitmap) {
            sampler = frame == null ? null : new BitmapShader(frame, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            if (sampler != null && android.os.Build.VERSION.SDK_INT >= 33) {
                sampler.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            }
            backdropPaint.setShader(sampler);
            if (frame == null && backdropNode != null) {
                backdropNode.discardDisplayList();
                refractionPaint.setShader(null);
                Shader empty = new android.graphics.LinearGradient(0, 0, 1, 0, 0, 0, Shader.TileMode.CLAMP);
                lens.setInputShader("content", empty);
                dispersedLens.setInputShader("content", empty);
                effect[0] = 0;
            }
        }
        bitmap = frame;
        this.width = width;
        this.height = height;
        this.displayWidth = displayWidth;
        this.displayHeight = displayHeight;
        this.preview = preview;
        invalidate();
    }

    public void backdropRegion(Bitmap frame,int left,int top,int regionWidth,int regionHeight) {
        backdrop(frame,frame.getWidth(),frame.getHeight(),regionWidth,regionHeight,false);
        regionLeft=left;regionTop=top;
    }

    @Override protected void onDraw(Canvas canvas) {
        if (sampler == null) return;
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;

        if (preview && backdropAnchor != null) {
            backdropAnchor.getLocationOnScreen(anchorLocation);
            getLocationOnScreen(location);
            float scale = Math.max((float) backdropAnchor.getWidth() / width,
                (float) backdropAnchor.getHeight() / height);
            transform.setScale(scale, scale);
            transform.postTranslate(anchorLocation[0] - location[0] + (backdropAnchor.getWidth() - width * scale) / 2,
                anchorLocation[1] - location[1] + (backdropAnchor.getHeight() - height * scale) / 2);
        } else {
            transform.setScale((float) (preview ? w : displayWidth) / width,
                (float) (preview ? h : displayHeight) / height);
            if (!preview) {
                (backdropAnchor == null ? this : backdropAnchor).getLocationOnScreen(location);
                transform.postTranslate(regionLeft-location[0], regionTop-location[1]);
            }
        }
        sampler.setLocalMatrix(transform);

        float density = getResources().getDisplayMetrics().density;
        float corner = Math.min((nativeCorner >= 0 ? nativeCorner : value(Control.CORNER)) * density, Math.min(w, h) / 2f);
        float blur = nativeBlur >= 0 ? nativeBlur : value(Control.BLUR) * density;
        float height = value(Control.HEIGHT) * density;
        float amount = value(Control.AMOUNT) * density;
        float dispersion = value(Control.DISPERSION) / 100f;

        outline.rewind();
        outline.addRoundRect(0, 0, w, h, corner, corner, Path.Direction.CW);
        boolean dark = (getResources().getConfiguration().uiMode & 48) == 32;

        if (lens != null && backdropNode != null && canvas.isHardwareAccelerated()) {
            updateEffect(w, h, corner, blur, height, amount, dispersion);
            canvas.save();
            canvas.clipPath(outline);
            if (blur == 0 && height > 0 && amount > 0) {
                // At zero blur sample the full captured display directly, including pixels
                // outside the bounds of this background's RenderNode.
                RuntimeShader shader = dispersion > 0 ? dispersedLens : lens;
                shader.setInputShader("content", sampler);
                refractionPaint.setShader(shader);
                canvas.drawRect(0, 0, w, h, refractionPaint);
            } else if (blur > 0) {
                android.graphics.RecordingCanvas recording = backdropNode.beginRecording(w, h);
                recording.drawRect(0, 0, w, h, backdropPaint);
                backdropNode.endRecording();
                canvas.drawRenderNode(backdropNode);
            } else {
                canvas.drawRect(0, 0, w, h, backdropPaint);
            }
            canvas.drawColor(tint != null ? tint : dark ? 0x26000000 : 0x26ffffff);
            if (edgeAlpha > 0) {
                highlight.setColorUniform("color", (edgeAlpha << 24) | 0x00ffffff);
                canvas.drawPath(outline, edgePaint);
            }
            canvas.restore();
        } else {
            canvas.save();
            canvas.clipPath(outline);
            canvas.drawRect(0, 0, w, h, backdropPaint);
            canvas.drawColor(tint != null ? tint : dark ? 0x33000000 : 0x33ffffff);
            edgePaint.setColor(dark ? 0x44ffffff : 0x22000000);
            edgePaint.setStrokeWidth(2 * density);
            if (edgeAlpha > 0) canvas.drawPath(outline, edgePaint);
            canvas.restore();
        }
    }

    private void updateEffect(int w, int h, float corner, float blur, float height, float amount, float dispersion) {
        if (effect[0] == w && effect[1] == h && effect[2] == corner && effect[3] == blur
            && effect[4] == height && effect[5] == amount && effect[6] == dispersion) return;
        effect[0] = w;
        effect[1] = h;
        effect[2] = corner;
        effect[3] = blur;
        effect[4] = height;
        effect[5] = amount;
        effect[6] = dispersion;
        outline.rewind();
        outline.addRoundRect(0, 0, w, h, corner, corner, Path.Direction.CW);
        backdropNode.setPosition(0, 0, w, h);
        RenderEffect chain = blur > 0 ? RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP) : null;
        if (height > 0 && amount > 0) {
            RuntimeShader shader = dispersion > 0 ? dispersedLens : lens;
            configureRefraction(shader, w, h, corner, height, amount, dispersion);
            if (chain != null) {
                RenderEffect refraction = RenderEffect.createRuntimeShaderEffect(shader, "content");
                chain = RenderEffect.createChainEffect(refraction, chain);
            }
        }
        backdropNode.setRenderEffect(chain);

        highlight.setFloatUniform("size", w, h);
        highlight.setFloatUniform("cornerRadii", corner, corner, corner, corner);
        highlight.setFloatUniform("angle", (float) (Math.PI / 4));
        highlight.setFloatUniform("falloff", 3f);
        edgePaint.setStrokeWidth(2 * getResources().getDisplayMetrics().density);
        edgePaint.setShader(highlight);
    }

    public static RenderEffect refractionEffect(RuntimeShader shader, float width, float height, float corner,
                                                float band, float amount, float dispersion) {
        configureRefraction(shader, width, height, corner, band, amount, dispersion);
        return RenderEffect.createRuntimeShaderEffect(shader, "content");
    }

    private static void configureRefraction(RuntimeShader shader, float width, float height, float corner,
                                            float band, float amount, float dispersion) {
        shader.setFloatUniform("size", width, height);
        shader.setFloatUniform("offset", 0f, 0f);
        shader.setFloatUniform("cornerRadii", corner, corner, corner, corner);
        shader.setFloatUniform("refractionHeight", band);
        shader.setFloatUniform("refractionAmount", -amount);
        shader.setFloatUniform("depthEffect", 0f);
        if (dispersion > 0) shader.setFloatUniform("chromaticAberration", dispersion);
    }

    private int value(Control control) {
        return Math.max(0, Math.min(control.max, settings.getInt(control.name(), control.initial)));
    }
}
