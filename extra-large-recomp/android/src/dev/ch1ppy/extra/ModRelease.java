package dev.ch1ppy.extra;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.security.MessageDigest;

enum ModRelease {
    RU("Shrek-RU-patch.zip", 4945848L, RussianPatch.PATCH_SHA256),
    RU_PAL("Shrek-RU-PAL-patch.zip", 4965353L, RussianPatch.PAL_PATCH_SHA256),
    HD("Shrek-HD-4x-v2.zip", 282799295L, "5e97335b143e94921ca7ff55ecfb370377a0a854cd4a36370b519bdd75c1a56c"),
    HD_PAL("Shrek-HD-4x-PAL-v2.zip", 320921710L, "2f6113aec24a152bffffed5708397a992a7839949fe977c4501f4cb506c9788e");

    static ModRelease hd(boolean pal) {
        return pal ? HD_PAL : HD;
    }

    static final String TAG = "v1.0.0";
    static final String REPO = "ch1ppyone/shrek-extra-large-recomp";
    private static final String DOWNLOAD = "https://github.com/" + REPO + "/releases/download/" + TAG + "/";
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

    private static HttpURLConnection open(URL url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setUseCaches(false);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("User-Agent", "Shrek-Extra-Large-Android");
        conn.setRequestProperty("Accept", "application/octet-stream");
        conn.setRequestProperty("Accept-Encoding", "identity");
        return conn;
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

    void download(File stage, Progress progress) throws IOException {
        try {
            HttpURLConnection conn = open(new URL(DOWNLOAD + filename));
            try {
                int status = conn.getResponseCode();
                if (status == 302 || status == 301 || status == 303 || status == 307 || status == 308) {
                    URI location = URI.create(conn.getHeaderField("Location"));
                    if (!"https".equals(location.getScheme()) || location.getHost() == null ||
                            !location.getHost().endsWith(".githubusercontent.com") ||
                            location.getUserInfo() != null || location.getPort() != -1)
                        throw new Failure(ACCESS);
                    conn.disconnect();
                    conn = open(location.toURL());
                }
                receive(conn, stage, progress);
            } finally {
                conn.disconnect();
            }
        } catch (Failure e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // A transport exception may include the signed asset URL.
            throw new Failure(NETWORK);
        }
    }
}
