package com.goydevv.studrblx.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import com.goydevv.studrblx.core.AiConfig;
import com.goydevv.studrblx.core.Studio;
import com.goydevv.studrblx.model.Instance;
import com.goydevv.studrblx.net.AiClient;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

/** AI chat dock panel: Luau help + script insertion, and text-to-animation for the Animation Editor. */
public final class AiAssistantPanel extends LinearLayout {

    /** Implemented by the Animation Editor so AI can drive it. */
    public interface AnimationHost {
        /** @return null on success, otherwise an error message. */
        String applyAnimationJson(String json);
    }

    private static final Pattern CODE = Pattern.compile("```([a-zA-Z]*)\\s*\\n(.*?)```", Pattern.DOTALL);

    private final Studio studio;
    private final AiConfig cfg;
    private final LinearLayout messages;
    private final ScrollView scroll;
    private final EditText input;
    private final TextView modeBtn;
    private final List<String[]> history = new ArrayList<>();
    private AnimationHost animHost;
    private boolean animateMode = false;
    private boolean busy = false;

    public AiAssistantPanel(Context ctx, Studio studio) {
        super(ctx);
        this.studio = studio;
        this.cfg = new AiConfig(ctx);
        setOrientation(VERTICAL);
        setBackgroundColor(Ui.INSTANCE.getPANEL());

        LinearLayout h = Ui.INSTANCE.header(ctx, "AI Assistant", Icons.INSTANCE.general(ctx, "AI", "AI"));
        h.addView(Ui.INSTANCE.button(ctx, "Settings", Ui.INSTANCE.getHOVER(), new Function1<View, Unit>() {
            @Override public Unit invoke(View v) { showSettings(); return Unit.INSTANCE; }
        }));
        h.addView(Ui.INSTANCE.button(ctx, "Clear", Ui.INSTANCE.getHOVER(), new Function1<View, Unit>() {
            @Override public Unit invoke(View v) { history.clear(); messages.removeAllViews(); return Unit.INSTANCE; }
        }));
        addView(h);

        modeBtn = Ui.INSTANCE.button(ctx, "Mode: Chat / Scripts", Ui.INSTANCE.getHOVER(), new Function1<View, Unit>() {
            @Override public Unit invoke(View v) {
                animateMode = !animateMode;
                refreshMode();
                return Unit.INSTANCE;
            }
        });
        addView(modeBtn);

        scroll = new ScrollView(ctx);
        messages = new LinearLayout(ctx);
        messages.setOrientation(VERTICAL);
        int pad = Ui.INSTANCE.dp(ctx, 8f);
        messages.setPadding(pad, pad, pad, pad);
        scroll.addView(messages, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        input = new EditText(ctx);
        input.setHint("Ask for a script, or describe an animation...");
        input.setTextColor(Ui.INSTANCE.getTEXT());
        input.setHintTextColor(Ui.INSTANCE.getDIM());
        input.setBackgroundColor(Ui.INSTANCE.getINPUT());
        input.setTextSize(13f);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setMaxLines(4);
        row.addView(input, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        row.addView(Ui.INSTANCE.button(ctx, "Send", Ui.INSTANCE.getACCENT(), new Function1<View, Unit>() {
            @Override public Unit invoke(View v) { send(); return Unit.INSTANCE; }
        }));
        addView(row);

        refreshMode();
        addBubble("assistant", "Hi! I can write and explain Luau scripts, and generate animations for the Animation Editor.\n\nOpen Settings to choose a provider and add your API key.");
    }

    public void setAnimationHost(AnimationHost host) { this.animHost = host; }

    private void refreshMode() {
        modeBtn.setText(animateMode ? "Mode: Animation maker (tap to switch)" : "Mode: Chat / Scripts (tap to switch)");
        input.setHint(animateMode ? "Describe an animation, e.g. 'R6 waving hello, 1.5s'" : "Ask for a script or help with Luau...");
    }

    private void addBubble(final String role, final String text) {
        Context ctx = getContext();
        boolean user = "user".equals(role);
        TextView tv = Ui.INSTANCE.text(ctx, text, 13f, Ui.INSTANCE.getTEXT(), false);
        tv.setTextIsSelectable(true);
        int p = Ui.INSTANCE.dp(ctx, 8f);
        tv.setPadding(p, p, p, p);
        tv.setBackgroundColor(user ? Ui.INSTANCE.getSELECT() : Ui.INSTANCE.getCARD());
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.INSTANCE.dp(ctx, 6f);
        messages.addView(tv, lp);
        if (!user) addActions(text);
        scroll.post(new Runnable() { @Override public void run() { scroll.fullScroll(View.FOCUS_DOWN); } });
    }

    private void addActions(String reply) {
        Matcher m = CODE.matcher(reply);
        int n = 0;
        while (m.find()) {
            final String lang = m.group(1).toLowerCase();
            final String code = m.group(2).trim();
            n++;
            if (lang.equals("json") && animHost != null) {
                addAction("Apply animation #" + n, new Runnable() { @Override public void run() {
                    String err = animHost.applyAnimationJson(code);
                    studio.toast(err == null ? "Animation loaded in editor" : "Animation error: " + err);
                } });
            } else if (lang.equals("lua") || lang.equals("luau") || lang.isEmpty()) {
                addAction("Insert script #" + n, new Runnable() { @Override public void run() { insertScript(code); } });
            }
        }
    }

    private void addAction(String label, final Runnable r) {
        TextView b = Ui.INSTANCE.button(getContext(), label, Ui.INSTANCE.getACCENT(), new Function1<View, Unit>() {
            @Override public Unit invoke(View v) { r.run(); return Unit.INSTANCE; }
        });
        messages.addView(b);
    }

    private void insertScript(String code) {
        try {
            Instance s = studio.insertObject("Script", null);
            if (s == null) { studio.toast("Could not create script"); return; }
            s.set("Source", code, true);
            studio.openScript(s);
            studio.toast("Script inserted");
        } catch (Throwable t) {
            studio.toast("Insert failed: " + t.getMessage());
        }
    }

    private void send() {
        if (busy) return;
        final String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        if (!cfg.isReady()) { addBubble("assistant", "No API key set. Tap Settings first."); showSettings(); return; }
        input.setText("");
        addBubble("user", text);
        history.add(new String[]{"user", text});
        busy = true;
        final TextView thinking = Ui.INSTANCE.text(getContext(), "Thinking...", 12f, Ui.INSTANCE.getDIM(), false);
        messages.addView(thinking);
        final String system = buildSystemPrompt();
        final List<String[]> snapshot = new ArrayList<>(history);
        new Thread(new Runnable() { @Override public void run() {
            String out; String err = null;
            try { out = AiClient.chat(cfg, system, snapshot); } catch (Throwable t) { out = null; err = t.getMessage() == null ? t.toString() : t.getMessage(); }
            final String fo = out; final String fe = err;
            post(new Runnable() { @Override public void run() {
                messages.removeView(thinking);
                busy = false;
                if (fe != null) { addBubble("assistant", "Error: " + fe); history.remove(history.size() - 1); }
                else { String r = fo == null || fo.isEmpty() ? "(empty reply)" : fo; history.add(new String[]{"assistant", r}); addBubble("assistant", r); }
            } });
        } }, "ai-chat").start();
    }

    private String buildSystemPrompt() {
        StringBuilder sb = new StringBuilder();
        sb.append("You are the built-in assistant of a mobile Roblox Studio clone. ");
        sb.append("Write Luau (Roblox) code. Put every script in a ```lua fenced block. Be concise; the screen is small.\n");
        if (animateMode) {
            sb.append("The user wants an ANIMATION. Reply with one short sentence and exactly one ```json block, no other code.\n");
            sb.append("Schema: {\"name\":string,\"rig\":\"R6\"|\"R15\",\"length\":seconds,\"loop\":bool,\"priority\":0-2,");
            sb.append("\"keys\":[{\"part\":string,\"t\":seconds,\"rx\":deg,\"ry\":deg,\"rz\":deg,\"style\":0-4,\"dir\":0-2}]}\n");
            sb.append("Rotations are degrees, relative to the rest pose (0,0,0). style: 0 Linear,1 Constant,2 Elastic,3 Cubic,4 Bounce. dir: 0 In,1 Out,2 InOut.\n");
            sb.append("R6 parts: Torso, Head, Left Arm, Right Arm, Left Leg, Right Leg. R15 parts: LowerTorso, UpperTorso, Head, LeftUpperArm, LeftLowerArm, LeftHand, RightUpperArm, RightLowerArm, RightHand, LeftUpperLeg, LeftLowerLeg, LeftFoot, RightUpperLeg, RightLowerLeg, RightFoot.\n");
            sb.append("Limbs swing about the X axis (rx). Add a key at t=0 and t=length for looping animations so they loop cleanly.\n");
        }
        try {
            ArrayList<Instance> sel = studio.getSelection();
            if (sel != null && !sel.isEmpty()) {
                sb.append("\nCurrently selected in Explorer:\n");
                int shown = 0;
                for (Instance i : sel) {
                    if (shown++ >= 5) break;
                    sb.append("- ").append(i.getName()).append(" (").append(i.getClassName()).append(")\n");
                    Object src = i.isA("LuaSourceContainer") ? i.get("Source") : null;
                    if (src instanceof String) {
                        String s = (String) src;
                        if (s.length() > 6000) s = s.substring(0, 6000) + "\n-- (truncated)";
                        sb.append("Source:\n```lua\n").append(s).append("\n```\n");
                    }
                }
            }
        } catch (Throwable ignored) { }
        return sb.toString();
    }

    private void showSettings() {
        final Context ctx = getContext();
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(VERTICAL);
        int p = Ui.INSTANCE.dp(ctx, 16f);
        box.setPadding(p, p, p, p);

        final Spinner sp = new Spinner(ctx);
        final String[] labels = {"Claude (Anthropic)", "OpenAI-compatible (OpenAI, OpenRouter, Groq, Ollama...)"};
        final String[] ids = {AiConfig.ANTHROPIC, AiConfig.OPENAI};
        sp.setAdapter(new ArrayAdapter<>(ctx, android.R.layout.simple_spinner_dropdown_item, labels));
        sp.setSelection(AiConfig.OPENAI.equals(cfg.provider()) ? 1 : 0);
        box.addView(sp);

        final EditText key = field(ctx, "API key", cfg.apiKey(), true);
        final EditText base = field(ctx, "Base URL", cfg.baseUrl(), false);
        final EditText model = field(ctx, "Model", cfg.model(), false);
        box.addView(key); box.addView(base); box.addView(model);
        TextView note = Ui.INSTANCE.text(ctx, "Your key is stored only on this device and sent only to the URL above.", 11f, Ui.INSTANCE.getDIM(), false);
        box.addView(note);

        sp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> a, View v, int pos, long id) {
                String prov = ids[pos];
                String rb = cfg.rawBase(prov), rm = cfg.rawModel(prov);
                base.setText(!rb.isEmpty() ? rb : AiConfig.ANTHROPIC.equals(prov) ? "https://api.anthropic.com" : "https://api.openai.com/v1");
                model.setText(!rm.isEmpty() ? rm : AiConfig.ANTHROPIC.equals(prov) ? "claude-sonnet-5-5" : "gpt-4o-mini");
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> a) { }
        });

        new AlertDialog.Builder(ctx)
                .setTitle("AI settings")
                .setView(box)
                .setPositiveButton("Save", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        cfg.save(ids[sp.getSelectedItemPosition()], key.getText().toString(), base.getText().toString(), model.getText().toString());
                        studio.toast("AI settings saved");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private EditText field(Context ctx, String hint, String value, boolean secret) {
        EditText e = new EditText(ctx);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        e.setTypeface(Typeface.MONOSPACE);
        e.setInputType(secret ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD) : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI));
        return e;
    }
}
