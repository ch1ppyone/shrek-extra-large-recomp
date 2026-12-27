package dev.ch1ppy.extra;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Queue;

// In-process HTTP fixture. No sockets, repository credentials or Android device.
public class CheckModRelease {
    private static final String TOKEN = "test_only";
    private static final String REDIRECT = "https://release-assets.githubusercontent.com/download?sig=unlogged";
    private static final Queue<Response> queue = new ArrayDeque<>();
    private static File stage;

    private static class Response extends HttpURLConnection {
        private final int code;
        private final String location;
        private final InputStream data;
        private final String expected;

        Response(String expected, int code, String location, InputStream data) {
            super(null);
            this.expected = expected;
            this.code = code;
            this.location = location;
            this.data = data;
            queue.add(this);
        }

        void urlForTest(URL request) { url = request; }
        public int getResponseCode() {
            assert !getInstanceFollowRedirects() && !getUseCaches();
            assert "https".equals(url.getProtocol());
            assert url.toString().equals(expected);
            String auth = getRequestProperty("Authorization");
            if (url.getHost().equals("api.github.com")) assert ("Bearer " + TOKEN).equals(auth);
            else assert auth == null;
            if (!expected.contains("/tags/")) assert "application/octet-stream".equals(getRequestProperty("Accept"));
            return code;
        }

        public String getHeaderField(String name) { return name.equals("Location") ? location : null; }
        public InputStream getInputStream() throws IOException {
            if (data == null) throw new IOException("unlogged " + TOKEN);
            return data;
        }
        public void connect() {}
        public void disconnect() {}
        public boolean usingProxy() { return false; }
    }

    private static final String API = "https://api.github.com/repos/ch1ppyone/shrek-extra-large-recomp/releases/";
    private static final String ASSET = API + "assets/4294967315";
    private static void metadata(String name, long size) {
        String text = "{\"tag_name\":\"" + ModRelease.TAG + "\",\"assets\":[{\"name\":\"" + name +
                "\",\"size\":" + size + ",\"id\":4294967315}]}";
        new Response(API + "tags/" + ModRelease.TAG, 200, null,
                new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    private static void reject(String token) throws IOException {
        try {
            ModRelease.RU.download(stage, token, percent -> true);
            throw new AssertionError("Unexpected success");
        } catch (IOException expected) {
            assert !expected.getMessage().contains(TOKEN) && !expected.getMessage().contains("unlogged");
            assert expected.getCause() == null;
            assert queue.isEmpty();
        }
    }

    public static void main(String[] args) throws IOException {
        URL.setURLStreamHandlerFactory(protocol -> protocol.startsWith("http") ? new URLStreamHandler() {
            protected HttpURLConnection openConnection(URL url) {
                assert !queue.isEmpty();
                Response next = queue.remove();
                next.urlForTest(url);
                return next;
            }
        } : null);
        File ru = new File(args[0]), hd = new File(args[1]), pal = new File(args[3]);
        stage = new File(args[2], "download.part");
        for (ModRelease mod : ModRelease.values()) {
            File source = mod == ModRelease.RU ? ru : mod == ModRelease.RU_PAL ? pal : hd;
            metadata(source.getName(), source.length());
            if (mod == ModRelease.RU) new Response(ASSET, 302, REDIRECT, null);
            new Response(mod == ModRelease.RU ? REDIRECT : ASSET, 200, null, Files.newInputStream(source.toPath()));
            int[] seen = {-1};
            mod.download(stage, TOKEN, percent -> {
                assert percent > seen[0] && percent <= 100;
                seen[0] = percent;
                return true;
            });
            assert seen[0] == 100 && queue.isEmpty() && stage.length() == mod.size;
        }
        reject(TOKEN + "\r\nX-Bad: bad");
        metadata(ru.getName(), ru.length() + 1);
        reject(TOKEN);
        metadata(pal.getName(), pal.length());
        reject(TOKEN);
        metadata(hd.getName(), hd.length());
        reject(TOKEN);
        for (String location : new String[]{"http://release-assets.githubusercontent.com/file",
                "https://release-assets.githubusercontent.com.evil.example/file", "https://api.github.com/retry",
                "https://evil@release-assets.githubusercontent.com/", "https://a.githubusercontent.com:8443/x"}) {
            metadata(ru.getName(), ru.length());
            new Response(ASSET, 302, location, null);
            reject(TOKEN);
        }
        metadata(ru.getName(), ru.length());
        new Response(ASSET, 302, REDIRECT, null);
        new Response(REDIRECT, 302, REDIRECT, null);
        reject(TOKEN);
        for (int length : new int[]{0, (int) ru.length(), (int) ru.length() + 1}) {
            metadata(ru.getName(), ru.length());
            new Response(ASSET, 200, null, new ByteArrayInputStream(new byte[length]));
            reject(TOKEN);
        }
        metadata(ru.getName(), ru.length());
        new Response(ASSET, 200, null, null);
        reject(TOKEN);
        System.out.println("PASS release metadata, USA RU redirect, PAL RU and HD streams, integrity, token isolation and errors");
    }
}
