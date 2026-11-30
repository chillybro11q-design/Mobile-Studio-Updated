package com.goydevv.studrblx.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import com.goydevv.studrblx.core.Studio;
import com.goydevv.studrblx.engine.AnimEditorModel;
import com.goydevv.studrblx.model.Instance;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import org.json.JSONArray;
import org.json.JSONObject;

/** Keyframe animation editor: timeline, pose sliders, 2D preview, import/export of KeyframeSequence. */
public final class AnimationEditorPanel extends LinearLayout implements AiAssistantPanel.AnimationHost {

    private final Studio studio;
    private AnimEditorModel model = AnimEditorModel.newRig(false);
    private boolean r15 = false;
    private String selJoint = "Torso";
    private AnimEditorModel.Key selKey = null;
    private float time = 0f;
    private boolean playing = false;
    private long lastTick;

    private final Timeline timeline;
    private final Preview preview;
    private final TextView info;
    private final TextView playBtn;
    private final TextView[] axisLabels = new TextView[3];
    private final SeekBar[] axisBars = new SeekBar[3];
    private boolean updatingBars = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!playing) return;
            long now = System.nanoTime();
            float dt = (now - lastTick) / 1e9f;
            lastTick = now;
            time += dt;
            if (time >= model.length) {
                if (model.looped) time = time % Math.max(0.01f, model.length);
                else { time = model.length; setPlaying(false); }
            }
            refreshAll(false);
            if (playing) handler.postDelayed(this, 16);
        }
    };

    public AnimationEditorPanel(Context ctx, Studio studio) {
        super(ctx);
        this.studio = studio;
        setOrientation(VERTICAL);
        setBackgroundColor(Ui.INSTANCE.getPANEL());
        addView(Ui.INSTANCE.header(ctx, "Animation Editor", Icons.INSTANCE.general(ctx, "Animation", "Anim")));

        // ---- toolbar ----
        HorizontalScrollView hs = new HorizontalScrollView(ctx);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(HORIZONTAL);
        hs.addView(bar);
        playBtn = btn(ctx, bar, "Play", new Runnable() { @Override public void run() { setPlaying(!playing); } });
        btn(ctx, bar, "+ Key", new Runnable() { @Override public void run() { addKeyHere(); } });
        btn(ctx, bar, "Del Key", new Runnable() { @Override public void run() { deleteKey(); } });
        btn(ctx, bar, "Easing", new Runnable() { @Override public void run() { cycleEasing(); } });
        btn(ctx, bar, "Loop", new Runnable() { @Override public void run() { model.looped = !model.looped; refreshAll(true); } });
        btn(ctx, bar, "Len -", new Runnable() { @Override public void run() { model.setLength(model.length - 0.25f); time = Math.min(time, model.length); refreshAll(true); } });
        btn(ctx, bar, "Len +", new Runnable() { @Override public void run() { model.setLength(model.length + 0.25f); refreshAll(true); } });
        btn(ctx, bar, "R6/R15", new Runnable() { @Override public void run() { switchRig(); } });
        btn(ctx, bar, "Mirror", new Runnable() { @Override public void run() { mirrorLR(); } });
        btn(ctx, bar, "Import", new Runnable() { @Override public void run() { importSelected(); } });
        btn(ctx, bar, "Export", new Runnable() { @Override public void run() { exportToWorkspace(); } });
        btn(ctx, bar, "New", new Runnable() { @Override public void run() { newAnimation(); } });
        addView(hs);

        info = Ui.INSTANCE.text(ctx, "", 12f, Ui.INSTANCE.getDIM(), false);
        int p = Ui.INSTANCE.dp(ctx, 6f);
        info.setPadding(p, p / 2, p, p / 2);
        addView(info);

        // ---- body: timeline (scrolls) + preview/pose ----
        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(HORIZONTAL);
        addView(body, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        ScrollView sv = new ScrollView(ctx);
        timeline = new Timeline(ctx);
        sv.addView(timeline, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(sv, new LayoutParams(0, LayoutParams.MATCH_PARENT, 3f));

        LinearLayout side = new LinearLayout(ctx);
        side.setOrientation(VERTICAL);
        preview = new Preview(ctx);
        side.addView(preview, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        String[] axes = {"X", "Y", "Z"};
        for (int i = 0; i < 3; i++) {
            final int ax = i;
            axisLabels[i] = Ui.INSTANCE.text(ctx, axes[i] + " 0", 11f, Ui.INSTANCE.getTEXT(), false);
            axisBars[i] = new SeekBar(ctx);
            axisBars[i].setMax(360);
            axisBars[i].setProgress(180);
            axisBars[i].setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar s, int v, boolean fromUser) { if (fromUser && !updatingBars) poseChanged(); }
                @Override public void onStartTrackingTouch(SeekBar s) { }
                @Override public void onStopTrackingTouch(SeekBar s) { }
            });
            side.addView(axisLabels[i]);
            side.addView(axisBars[i]);
        }
        body.addView(side, new LayoutParams(0, LayoutParams.MATCH_PARENT, 2f));
        refreshAll(true);
    }

    // ------------------------------------------------------------------ helpers
    private TextView btn(Context ctx, LinearLayout parent, String label, final Runnable r) {
        TextView b = Ui.INSTANCE.button(ctx, label, Ui.INSTANCE.getHOVER(), new Function1<View, Unit>() {
            @Override public Unit invoke(View v) { try { r.run(); } catch (Throwable t) { studio.toast("Animation editor: " + t.getMessage()); } return Unit.INSTANCE; }
        });
        parent.addView(b);
        return b;
    }

    private void setPlaying(boolean on) {
        playing = on;
        playBtn.setText(on ? "Pause" : "Play");
        if (on) {
            if (time >= model.length) time = 0f;
            lastTick = System.nanoTime();
            handler.post(ticker);
        } else {
            handler.removeCallbacks(ticker);
        }
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        handler.removeCallbacks(ticker);
        playing = false;
    }

    private void refreshAll(boolean full) {
        if (full) timeline.requestLayout();
        timeline.invalidate();
        preview.invalidate();
        float[] e = model.sampleEuler(selJoint, time);
        updatingBars = true;
        String[] axes = {"X", "Y", "Z"};
        for (int i = 0; i < 3; i++) {
            float v = Math.max(-180f, Math.min(180f, e[i]));
            axisBars[i].setProgress(Math.round(v) + 180);
            axisLabels[i].setText(String.format(Locale.US, "%s %.0f deg", axes[i], e[i]));
        }
        updatingBars = false;
        if (full || !playing) {
            info.setText(String.format(Locale.US, "%s  |  %s  |  %.2fs / %.2fs  |  %s  |  %s%s",
                    model.name, selJoint, time, model.length, r15 ? "R15" : "R6",
                    model.looped ? "loop" : "once",
                    selKey != null ? "  |  key: " + AnimEditorModel.STYLES[selKey.style] + " " + AnimEditorModel.DIRS[selKey.dir] : ""));
        }
    }

    // ------------------------------------------------------------------ actions
    private void poseChanged() {
        float rx = axisBars[0].getProgress() - 180, ry = axisBars[1].getProgress() - 180, rz = axisBars[2].getProgress() - 180;
        selKey = model.setKey(selJoint, time, rx, ry, rz);
        refreshAll(true);
    }

    private void addKeyHere() {
        float[] e = model.sampleEuler(selJoint, time);
        selKey = model.setKey(selJoint, time, e[0], e[1], e[2]);
        refreshAll(true);
    }

    private void deleteKey() {
        if (selKey == null) selKey = model.keyAt(selJoint, time, 0.03f);
        if (selKey == null) { studio.toast("No key selected"); return; }
        model.removeKey(selJoint, selKey);
        selKey = null;
        refreshAll(true);
    }

    private void cycleEasing() {
        AnimEditorModel.Key k = selKey != null ? selKey : model.keyAt(selJoint, time, 0.03f);
        if (k == null) { studio.toast("Select a keyframe first"); return; }
        selKey = k;
        // cycle through (style, dir) combinations
        int combo = k.style * 3 + k.dir + 1;
        combo %= (AnimEditorModel.STYLES.length * 3);
        k.style = combo / 3;
        k.dir = combo % 3;
        refreshAll(true);
    }

    private void switchRig() {
        r15 = !r15;
        AnimEditorModel m = AnimEditorModel.newRig(r15);
        m.name = model.name; m.length = model.length; m.looped = model.looped; m.priority = model.priority;
        model = m;
        selJoint = r15 ? "UpperTorso" : "Torso";
        selKey = null;
        studio.toast("Switched to " + (r15 ? "R15" : "R6") + " (keys cleared)");
        refreshAll(true);
    }

    private static String mirrorName(String n) {
        if (n.startsWith("Left ")) return "Right " + n.substring(5);
        if (n.startsWith("Right ")) return "Left " + n.substring(6);
        if (n.startsWith("Left")) return "Right" + n.substring(4);
        if (n.startsWith("Right")) return "Left" + n.substring(5);
        return null;
    }

    /** Copies the selected Left/Right limb's keys onto its counterpart (Y and Z rotation negated). */
    private void mirrorLR() {
        String other = mirrorName(selJoint);
        if (other == null) { studio.toast("Select a Left/Right limb to mirror"); return; }
        ArrayList<AnimEditorModel.Key> src = model.tracks.get(selJoint);
        if (src == null || src.isEmpty()) { studio.toast("No keys to mirror"); return; }
        ArrayList<AnimEditorModel.Key> dst = model.track(other);
        dst.clear();
        for (AnimEditorModel.Key k : src) {
            AnimEditorModel.Key c = k.copy();
            c.ry = -c.ry; c.rz = -c.rz; c.px = -c.px;
            dst.add(c);
        }
        studio.toast("Mirrored to " + other);
        refreshAll(true);
    }

    private void newAnimation() {
        setPlaying(false);
        model = AnimEditorModel.newRig(r15);
        selKey = null; time = 0f;
        selJoint = r15 ? "UpperTorso" : "Torso";
        refreshAll(true);
    }

    private void exportToWorkspace() {
        if (model.isEmpty()) { studio.toast("Add some keyframes first"); return; }
        Instance seq = model.toKeyframeSequence();
        Instance ws = studio.getModel().getService("Workspace");
        seq.setParent(ws, -1);
        studio.select(Collections.singletonList(seq));
        studio.toast("Exported KeyframeSequence '" + model.name + "' to Workspace");
    }

    private void importSelected() {
        ArrayList<Instance> sel = studio.getSelection();
        Instance seq = null;
        if (sel != null) {
            for (Instance i : sel) {
                if ("KeyframeSequence".equals(i.getClassName())) { seq = i; break; }
                for (Instance d : i.descendants(new ArrayList<Instance>())) if ("KeyframeSequence".equals(d.getClassName())) { seq = d; break; }
                if (seq != null) break;
            }
        }
        if (seq == null) { studio.toast("Select a KeyframeSequence in the Explorer first"); return; }
        AnimEditorModel m = AnimEditorModel.fromSequence(seq);
        if (m == null) { studio.toast("That KeyframeSequence has no poses"); return; }
        setPlaying(false);
        model = m;
        r15 = m.tracks.containsKey("UpperTorso") || m.tracks.containsKey("LowerTorso");
        selJoint = m.tracks.isEmpty() ? "Torso" : m.tracks.keySet().iterator().next();
        selKey = null; time = 0f;
        studio.toast("Imported '" + m.name + "'");
        refreshAll(true);
    }

    // ------------------------------------------------------------------ AI hook
    @Override public String applyAnimationJson(String json) {
        try {
            String s = json.trim();
            JSONObject j = new JSONObject(s);
            boolean rig15 = "R15".equalsIgnoreCase(j.optString("rig", "R6"));
            AnimEditorModel m = AnimEditorModel.newRig(rig15);
            m.name = j.optString("name", "AIAnimation");
            m.length = Math.max(0.1f, Math.min(30f, (float) j.optDouble("length", 1.0)));
            m.looped = j.optBoolean("loop", true);
            m.priority = Math.max(0, Math.min(2, j.optInt("priority", 2)));
            JSONArray keys = j.getJSONArray("keys");
            int added = 0;
            for (int i = 0; i < keys.length(); i++) {
                JSONObject k = keys.getJSONObject(i);
                String part = k.optString("part", "");
                if (part.isEmpty()) continue;
                AnimEditorModel.Key key = m.setKey(part, (float) k.optDouble("t", 0), (float) k.optDouble("rx", 0), (float) k.optDouble("ry", 0), (float) k.optDouble("rz", 0));
                key.style = Math.max(0, Math.min(4, k.optInt("style", 0)));
                key.dir = Math.max(0, Math.min(2, k.optInt("dir", 1)));
                added++;
            }
            if (added == 0) return "no keys in JSON";
            setPlaying(false);
            model = m; r15 = rig15; selKey = null; time = 0f;
            selJoint = m.tracks.keySet().iterator().next();
            for (String n : m.tracks.keySet()) if (!m.tracks.get(n).isEmpty()) { selJoint = n; break; }
            refreshAll(true);
            return null;
        } catch (Throwable t) {
            return t.getMessage() == null ? t.toString() : t.getMessage();
        }
    }

    // ================================================================== Timeline view
    private final class Timeline extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float labelW, rowH, rulerH;
        private AnimEditorModel.Key dragKey;
        private boolean scrubbing;

        Timeline(Context c) {
            super(c);
            float d = c.getResources().getDisplayMetrics().density;
            labelW = 96 * d; rowH = 30 * d; rulerH = 26 * d;
            p.setTextSize(11 * d);
        }

        @Override protected void onMeasure(int w, int h) {
            int rows = model.tracks.size();
            setMeasuredDimension(MeasureSpec.getSize(w), (int) (rulerH + rowH * rows + 4));
        }

        private float timeToX(float t) { return labelW + (getWidth() - labelW - 12) * (t / Math.max(0.01f, model.length)); }
        private float xToTime(float x) { return Math.max(0f, Math.min(model.length, (x - labelW) / Math.max(1f, getWidth() - labelW - 12) * model.length)); }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(Ui.INSTANCE.getEDITOR_BG());
            // ruler
            p.setColor(Ui.INSTANCE.getHEADER());
            c.drawRect(0, 0, getWidth(), rulerH, p);
            p.setColor(Ui.INSTANCE.getDIM());
            float step = model.length <= 2 ? 0.25f : model.length <= 6 ? 0.5f : 1f;
            for (float t = 0; t <= model.length + 0.001f; t += step) {
                float x = timeToX(t);
                c.drawLine(x, rulerH * 0.6f, x, rulerH, p);
                c.drawText(String.format(Locale.US, "%.2g", t), x + 2, rulerH * 0.55f, p);
            }
            int i = 0;
            for (java.util.Map.Entry<String, ArrayList<AnimEditorModel.Key>> e : model.tracks.entrySet()) {
                float y = rulerH + i * rowH;
                boolean sel = e.getKey().equals(selJoint);
                p.setColor(sel ? Ui.INSTANCE.getSELECT() : (i % 2 == 0 ? Ui.INSTANCE.getPANEL() : Ui.INSTANCE.getROW_ALT()));
                c.drawRect(0, y, getWidth(), y + rowH, p);
                p.setColor(Ui.INSTANCE.getTEXT());
                c.drawText(e.getKey(), 6, y + rowH * 0.65f, p);
                for (AnimEditorModel.Key k : e.getValue()) {
                    float x = timeToX(k.t), cy = y + rowH / 2f, r = rowH * 0.28f;
                    Path d = new Path();
                    d.moveTo(x, cy - r); d.lineTo(x + r, cy); d.lineTo(x, cy + r); d.lineTo(x - r, cy); d.close();
                    p.setColor(k == selKey ? 0xFFFFC107 : Ui.INSTANCE.getACCENT());
                    c.drawPath(d, p);
                }
                i++;
            }
            // playhead
            p.setColor(0xFFFF4444);
            p.setStrokeWidth(3f);
            float px = timeToX(time);
            c.drawLine(px, 0, px, getHeight(), p);
            p.setStrokeWidth(1f);
            p.setColor(Ui.INSTANCE.getBORDER());
            c.drawLine(labelW, 0, labelW, getHeight(), p);
        }

        private AnimEditorModel.Key hitKey(String joint, float x) {
            ArrayList<AnimEditorModel.Key> l = model.tracks.get(joint);
            if (l == null) return null;
            AnimEditorModel.Key best = null; float bd = rowH * 0.6f;
            for (AnimEditorModel.Key k : l) { float d = Math.abs(timeToX(k.t) - x); if (d < bd) { bd = d; best = k; } }
            return best;
        }

        private String jointAtY(float y) {
            int idx = (int) ((y - rulerH) / rowH);
            if (idx < 0 || idx >= model.tracks.size()) return null;
            return new ArrayList<>(model.tracks.keySet()).get(idx);
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            float x = ev.getX(), y = ev.getY();
            switch (ev.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    dragKey = null; scrubbing = false;
                    if (y < rulerH || x < labelW) {
                        if (x >= labelW) { scrubbing = true; time = xToTime(x); }
                        else { String j = jointAtY(y); if (j != null) { selJoint = j; selKey = null; } }
                    } else {
                        String j = jointAtY(y);
                        if (j != null) {
                            selJoint = j;
                            AnimEditorModel.Key k = hitKey(j, x);
                            selKey = k;
                            if (k != null) { dragKey = k; time = k.t; } else { scrubbing = true; time = xToTime(x); }
                        }
                    }
                    refreshAll(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragKey != null) { model.moveKey(selJoint, dragKey, xToTime(x)); time = dragKey.t; refreshAll(true); }
                    else if (scrubbing) { time = xToTime(x); refreshAll(true); }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragKey = null; scrubbing = false;
                    return true;
            }
            return super.onTouchEvent(ev);
        }
    }

    // ================================================================== 2D side-view preview
    private final class Preview extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Preview(Context c) {
            super(c);
            p.setStrokeWidth(6f * c.getResources().getDisplayMetrics().density);
            p.setStrokeCap(Paint.Cap.ROUND);
        }

        private float rx(String joint) { return model.sampleEuler(joint, time)[0]; }

        private void seg(Canvas c, float x, float y, float len, float deg, int color, float[] out) {
            double a = Math.toRadians(deg);
            float nx = x + (float) Math.sin(a) * len, ny = y + (float) Math.cos(a) * len;
            p.setColor(color);
            c.drawLine(x, y, nx, ny, p);
            out[0] = nx; out[1] = ny;
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(Ui.INSTANCE.getEDITOR_BG());
            float s = Math.min(getWidth(), getHeight()) / 230f;
            float hipX = getWidth() / 2f, hipY = getHeight() * 0.55f;
            String torso = r15 ? "UpperTorso" : "Torso";
            float lean = rx(torso) + (r15 ? rx("LowerTorso") : 0f);
            // torso goes up from hip: angle measured from "down", so up = 180
            float[] o = new float[2];
            seg(c, hipX, hipY, 60 * s, 180f + lean, 0xFFB0BEC5, o);
            float shX = o[0], shY = o[1];
            seg(c, shX, shY, 22 * s, 180f + lean + rx("Head"), 0xFFFFCC80, o);
            // legs
            int left = 0xFF90CAF9, right = 0xFF64B5F6;
            if (r15) {
                legR15(c, hipX, hipY, s, "Left", left); legR15(c, hipX, hipY, s, "Right", right);
                armR15(c, shX, shY, s, lean, "Left", left); armR15(c, shX, shY, s, lean, "Right", right);
            } else {
                seg(c, hipX, hipY, 55 * s, rx("Left Leg"), left, o);
                seg(c, hipX, hipY, 55 * s, rx("Right Leg"), right, o);
                seg(c, shX, shY, 48 * s, lean + rx("Left Arm"), left, o);
                seg(c, shX, shY, 48 * s, lean + rx("Right Arm"), right, o);
            }
            p.setColor(Ui.INSTANCE.getDIM());
            p.setStrokeWidth(2f);
            c.drawLine(0, hipY + 55 * s, getWidth(), hipY + 55 * s, p);
            p.setStrokeWidth(6f * getResources().getDisplayMetrics().density);
        }

        private void legR15(Canvas c, float x, float y, float s, String side, int col) {
            float[] o = new float[2];
            float a = rx(side + "UpperLeg");
            seg(c, x, y, 28 * s, a, col, o);
            float b = a + rx(side + "LowerLeg");
            seg(c, o[0], o[1], 27 * s, b, col, o);
            seg(c, o[0], o[1], 8 * s, b + rx(side + "Foot") + 90f, col, new float[2]);
        }

        private void armR15(Canvas c, float x, float y, float s, float lean, String side, int col) {
            float[] o = new float[2];
            float a = lean + rx(side + "UpperArm");
            seg(c, x, y, 24 * s, a, col, o);
            float b = a + rx(side + "LowerArm");
            seg(c, o[0], o[1], 22 * s, b, col, o);
            seg(c, o[0], o[1], 8 * s, b + rx(side + "Hand"), col, new float[2]);
        }
    }
}
