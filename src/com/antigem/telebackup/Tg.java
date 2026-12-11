package com.antigem.telebackup;

import org.json.JSONObject;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.Charset;

/** Minimal Telegram Bot API client with streaming upload (keeps file size limit at 50 MB). */
public class Tg {
    public interface Progress {
        void on(long sent, long total);
    }

    public static class Err extends Exception {
        public final int code;
        public final int retry;

        public Err(int code, int retry, String msg) {
            super(msg);
            this.code = code;
            this.retry = retry;
        }
    }

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private final String base;

    public Tg(String token) {
        base = "https://api.telegram.org/bot" + token.trim();
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        try { in.close(); } catch (Exception ignored) { }
        return new String(bos.toByteArray(), UTF8);
    }

    private JSONObject parse(HttpURLConnection c) throws Exception {
        int code = c.getResponseCode();
        String body = readAll(code >= 400 ? c.getErrorStream() : c.getInputStream());
        JSONObject j;
        try {
            j = new JSONObject(body);
        } catch (Exception e) {
            throw new Err(code, 0, "Bad response (HTTP " + code + ")");
        }
        if (!j.optBoolean("ok")) {
            JSONObject par = j.optJSONObject("parameters");
            int retry = par == null ? 0 : par.optInt("retry_after", 0);
            throw new Err(j.optInt("error_code", code), retry, j.optString("description", "error"));
        }
        return j;
    }

    public JSONObject api(String method, String... kv) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (sb.length() > 0) sb.append('&');
            sb.append(URLEncoder.encode(kv[i], "UTF-8")).append('=')
              .append(URLEncoder.encode(kv[i + 1], "UTF-8"));
        }
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/" + method).openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setConnectTimeout(20000);
        c.setReadTimeout(45000);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
        try (OutputStream o = c.getOutputStream()) {
            o.write(sb.toString().getBytes(UTF8));
        }
        return parse(c);
    }

    public JSONObject getMe() throws Exception {
        return api("getMe").optJSONObject("result");
    }

    public JSONObject getUpdates() throws Exception {
        return api("getUpdates", "timeout", "0", "limit", "50");
    }

    public void sendMessage(String text) throws Exception {
        if (text != null && text.length() > 4000) text = text.substring(0, 3990) + "\u2026";
        api("sendMessage",
                "chat_id", chatId,
                "text", text == null ? "" : text,
                "parse_mode", "HTML",
                "disable_web_page_preview", "true");
    }

    private String chatId = "";

    public Tg withChat(String chat) {
        chatId = chat;
        return this;
    }

    private static void field(OutputStream out, String boundary, String name, String value) throws IOException {
        out.write(("--" + boundary + "\r\n").getBytes(UTF8));
        out.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(UTF8));
        out.write(value.getBytes(UTF8));
        out.write("\r\n".getBytes(UTF8));
    }

    private static String escName(String s) {
        return s.replace("\"", "_").replace("\r", " ").replace("\n", " ");
    }

    public JSONObject sendDocument(File file, String caption, Progress progress) throws Exception {
        return sendDocument(file, 0, file.length(), file.getName(), caption, progress);
    }

    /** Uploads only file[offset .. offset+length) but shows it under the given filename. */
    public JSONObject sendDocument(File file, long offset, long length, String filename,
                                   String caption, Progress progress) throws Exception {
        String boundary = "----TBBoundary" + System.currentTimeMillis();
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/sendDocument").openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setConnectTimeout(30000);
        c.setReadTimeout(900000);
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        c.setChunkedStreamingMode(256 * 1024);

        try (OutputStream raw = c.getOutputStream();
             BufferedOutputStream out = new BufferedOutputStream(raw, 256 * 1024)) {
            field(out, boundary, "chat_id", chatId);
            if (caption != null && !caption.isEmpty()) {
                field(out, boundary, "caption", caption.length() > 1024 ? caption.substring(0, 1020) + "\u2026" : caption);
                field(out, boundary, "parse_mode", "HTML");
            }
            out.write(("--" + boundary + "\r\n").getBytes(UTF8));
            out.write(("Content-Disposition: form-data; name=\"document\"; filename=\"" + escName(filename) + "\"\r\n").getBytes(UTF8));
            out.write(("Content-Type: " + Util.mime(file.getName()) + "\r\n\r\n").getBytes(UTF8));
            byte[] buf = new byte[64 * 1024];
            long sent = 0;
            java.io.RandomAccessFile raf = new java.io.RandomAccessFile(file, "r");
            try {
                raf.seek(offset);
                while (sent < length) {
                    int want = (int) Math.min(buf.length, length - sent);
                    int n = raf.read(buf, 0, want);
                    if (n < 0) break;
                    out.write(buf, 0, n);
                    sent += n;
                    if (progress != null) progress.on(sent, length);
                }
            } finally {
                try { raf.close(); } catch (Exception ignored) { }
            }
            out.write("\r\n".getBytes(UTF8));
            out.write(("--" + boundary + "--\r\n").getBytes(UTF8));
            out.flush();
        }
        JSONObject res = parse(c);
        return res.optJSONObject("result");
    }
}
