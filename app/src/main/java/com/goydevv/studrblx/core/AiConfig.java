package com.goydevv.studrblx.core;

import android.content.Context;
import android.content.SharedPreferences;

/** User-chosen AI provider settings. Stored in app-private SharedPreferences. */
public final class AiConfig {
    public static final String ANTHROPIC = "anthropic";
    public static final String OPENAI = "openai"; // any OpenAI-compatible endpoint

    private final SharedPreferences prefs;

    public AiConfig(Context ctx) {
        this.prefs = ctx.getApplicationContext().getSharedPreferences("studrblx_ai", Context.MODE_PRIVATE);
    }

    public String provider() { return prefs.getString("provider", ANTHROPIC); }
    public String apiKey() { return prefs.getString("key", ""); }

    public String baseUrl() {
        String def = ANTHROPIC.equals(provider()) ? "https://api.anthropic.com" : "https://api.openai.com/v1";
        String v = prefs.getString("base_" + provider(), def);
        return v == null || v.trim().isEmpty() ? def : v.trim();
    }

    public String model() {
        String def = ANTHROPIC.equals(provider()) ? "claude-sonnet-5-5" : "gpt-4o-mini";
        String v = prefs.getString("model_" + provider(), def);
        return v == null || v.trim().isEmpty() ? def : v.trim();
    }

    public boolean isReady() { return !apiKey().trim().isEmpty() || isLocalOpenAi(); }

    /** Local servers (Ollama, LM Studio) accept an empty key. */
    private boolean isLocalOpenAi() {
        if (!OPENAI.equals(provider())) return false;
        String b = baseUrl();
        return b.contains("localhost") || b.contains("127.0.0.1") || b.contains("10.0.2.2");
    }

    public void save(String provider, String key, String baseUrl, String model) {
        prefs.edit()
                .putString("provider", provider)
                .putString("key", key == null ? "" : key.trim())
                .putString("base_" + provider, baseUrl == null ? "" : baseUrl.trim())
                .putString("model_" + provider, model == null ? "" : model.trim())
                .apply();
    }

    public String rawBase(String provider) { return prefs.getString("base_" + provider, ""); }
    public String rawModel(String provider) { return prefs.getString("model_" + provider, ""); }
}
