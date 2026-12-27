package dev.ch1ppy.extra;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

enum ModRelease {
    RU("Shrek-RU-patch.zip", 4945848L, RussianPatch.PATCH_SHA256),
    RU_PAL("Shrek-RU-PAL-patch.zip", 4965353L, RussianPatch.PAL_PATCH_SHA256),
    HD("Shrek-HD-4x.zip", 215228438L, "64b506c0215ec2e5e7c20735b3f0a01416c03bca11ef8af126d24c38b103f9e0");

    static final String TAG = "mods-v0.1.0-alpha.1";
    static final String REPO = "ch1ppyone/shrek-extra-large-recomp";
    private static final String API = "https://api.github.com/repos/" + REPO + "/releases/";
    private static final String BAD_FILE = "Размер или SHA-256 файла релиза не совпадает.";
    private static final String ACCESS = "Проверьте доступ к репозиторию и наличие релиза.";
    private static final String NETWORK = "Не удалось загрузить файл с GitHub. Проверьте соединение.";
    private final String filename;
    final String sha;
    final long size;

    ModRelease(String filename, long size, String sha) {
        this.filename = filename;
        this.size = size;
        this.sha = sha;
    }

    interface Progress {
        boolean update(int percent);
    }

    private static class Failure extends IOException {
        Failure(String message) { super(message); }
    }

    private static HttpURLConnection open(URL url, String accept, String token) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setUseCaches(false);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("User-Agent", "Shrek-Extra-Large-Android");
        conn.setRequestProperty("Accept", accept);
        conn.setRequestProperty("Accept-Encoding", "identity");
        if (!token.isEmpty() && "api.github.com".equals(url.getHost()))
            conn.setRequestProperty("Authorization", "Bearer " + token);
        return conn;
    }

    private long assetId(String token) throws IOException, JSONException {
        HttpURLConnection conn = open(new URL(API + "tags/" + TAG), "application/vnd.github+json", token);
        ByteArrayOutputStream metadata = new ByteArrayOutputStream();
        try {
            if (conn.getResponseCode() != 200) throw new Failure(ACCESS);
            try (InputStream input = conn.getInputStream()) {
                byte[] buffer = new byte[16384];
                for (int n; (n = input.read(buffer)) != -1; ) {
                    if (metadata.size() + n > 1 << 20) throw new Failure(ACCESS);
                    metadata.write(buffer, 0, n);
                }
            }
        } finally {
            conn.disconnect();
        }
        JSONObject release = new JSONObject(new String(metadata.toByteArray(), StandardCharsets.UTF_8));
        if (!TAG.equals(release.getString("tag_name"))) throw new Failure(ACCESS);
        JSONArray files = release.getJSONArray("assets");
        for (int i = 0; i < files.length(); i++) {
            JSONObject item = files.getJSONObject(i);
            if (!filename.equals(item.getString("name"))) continue;
            if (item.getLong("size") != size) throw new Failure(BAD_FILE);
            long id = item.getLong("id");
            if (id > 0) return id;
        }
        throw new Failure(ACCESS);
    }

    private void receive(HttpURLConnection conn, File target, Progress progress) throws IOException {
        if (conn.getResponseCode() != 200) throw new Failure(ACCESS);
        long length = conn.getContentLengthLong();
        if (length != -1 && length != size) throw new Failure(BAD_FILE);
        MessageDigest hash = DiscImage.digest("SHA-256");
        try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(target)) {
            byte[] buf = new byte[128 * 1024];
            long total = 0;
            int previous = -1;
            for (int n; (n = in.read(buf)) != -1; ) {
                total += n;
                if (total > size) throw new Failure(BAD_FILE);
                hash.update(buf, 0, n);
                out.write(buf, 0, n);
                int percent = (int) (100 * total / size);
                if (percent != previous && !progress.update(percent)) throw new Failure("Копирование отменено.");
                previous = percent;
            }
            if (total != size || !sha.equals(DiscImage.hex(hash.digest()))) throw new Failure(BAD_FILE);
            out.getFD().sync();
        }
    }

    void download(File stage, String token, Progress progress) throws IOException {
        if (!token.matches("[a-zA-Z0-9_]{0,255}")) throw new Failure(ACCESS);
        try {
            URL api = new URL(API + "assets/" + assetId(token));
            HttpURLConnection conn = open(api, "application/octet-stream", token);
            try {
                int status = conn.getResponseCode();
                if (status == 302 || status == 301 || status == 303 || status == 307 || status == 308) {
                    URI location = URI.create(conn.getHeaderField("Location"));
                    if (!"https".equals(location.getScheme()) || location.getHost() == null ||
                            !location.getHost().endsWith(".githubusercontent.com") ||
                            location.getUserInfo() != null || location.getPort() != -1)
                        throw new Failure(ACCESS);
                    conn.disconnect();
                    conn = open(location.toURL(), "application/octet-stream", "");
                }
                receive(conn, stage, progress);
            } finally {
                conn.disconnect();
            }
        } catch (Failure e) {
            throw e;
        } catch (IOException | JSONException | RuntimeException e) {
            // A transport exception may include the signed asset URL or a request header.
            throw new Failure(NETWORK);
        }
    }
}
