package com.goydevv.studrblx.net;

import com.goydevv.studrblx.core.AiConfig;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Minimal chat client for Anthropic and OpenAI-compatible APIs.
 * Uses HttpURLConnection directly because net.Http strips x-api-key for non-Roblox hosts.
 * Blocking: call from a background thread.
 */
public final class AiClient {
    private AiClient() {}

    public static String chat(AiConfig cfg, String system, List<String[]> history) throws Exception {
        if (AiConfig.ANTHROPIC.equals(cfg.provider())) return anthropic(cfg, system, history);
        return openai(cfg, system, history);
    }

    private static String anthropic(AiConfig cfg, String system, List<String[]> history) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", cfg.model());
        body.put("max_tokens", 4096);
        body.put("system", system);
        JSONArray msgs = new JSONArray();
        for (String[] m : history) msgs.put(new JSONObject().put("role", m[0]).put("content", m[1]));
        body.put("messages", msgs);
        String base = trimSlash(cfg.baseUrl());
        String url = base.endsWith("/v1") ? base + "/messages" : base + "/v1/messages";
        String res = post(url, body.toString(), "x-api-key", cfg.apiKey(), "anthropic-version", "2023-06-01");
        JSONObject j = new JSONObject(res);
        JSONArray content = j.optJSONArray("content");
        StringBuilder sb = new StringBuilder();
        if (content != null) {
            for (int i = 0; i < content.length(); i++) {
                JSONObject c = content.optJSONObject(i);
                if (c != null && "text".equals(c.optString("type"))) sb.append(c.optString("text"));
            }
        }
        return sb.toString();
    }

    private static String openai(AiConfig cfg, String system, List<String[]> history) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", cfg.model());
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role", "system").put("content", system));
        for (String[] m : history) msgs.put(new JSONObject().put("role", m[0]).put("content", m[1]));
        body.put("messages", msgs);
        String url = trimSlash(cfg.baseUrl()) + "/chat/completions";
        String key = cfg.apiKey().trim();
        String res = key.isEmpty()
                ? post(url, body.toString(), null, null, null, null)
                : post(url, body.toString(), "Authorization", "Bearer " + key, null, null);
        JSONObject j = new JSONObject(res);
        JSONArray choices = j.optJSONArray("choices");
        if (choices == null || choices.length() == 0) return "";
        JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
        return msg == null ? "" : msg.optString("content", "");
    }

    private static String trimSlash(String s) {
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static String post(String url, String json, String h1, String v1, String h2, String v2) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(20000);
            c.setReadTimeout(120000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            if (h1 != null) c.setRequestProperty(h1, v1);
            if (h2 != null) c.setRequestProperty(h2, v2);
            byte[] data = json.getBytes(StandardCharsets.UTF_8);
            OutputStream os = c.getOutputStream();
            os.write(data);
            os.close();
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = in == null ? "" : readAll(in);
            if (code >= 400) throw new Exception(errorMessage(code, text));
            return text;
        } finally {
            c.disconnect();
        }
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String errorMessage(int code, String body) {
        try {
            JSONObject j = new JSONObject(body);
            Object err = j.opt("error");
            if (err instanceof JSONObject) return "HTTP " + code + ": " + ((JSONObject) err).optString("message", body);
            if (err != null) return "HTTP " + code + ": " + err;
        } catch (Exception ignored) { }
        String b = body.length() > 300 ? body.substring(0, 300) : body;
        return "HTTP " + code + (b.isEmpty() ? "" : ": " + b);
    }
}
