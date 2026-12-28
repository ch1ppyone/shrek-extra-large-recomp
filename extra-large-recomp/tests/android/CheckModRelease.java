package dev.ch1ppy.extra;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLStreamHandler;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Queue;

// In-process HTTP fixture. No sockets, repository credentials or Android device.
public class CheckModRelease {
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
            assert getRequestProperty("Authorization") == null;
            assert "application/octet-stream".equals(getRequestProperty("Accept"));
            return code;
        }

        public String getHeaderField(String name) { return name.equals("Location") ? location : null; }
        public InputStream getInputStream() throws IOException {
            if (data == null) throw new IOException("unlogged");
            return data;
        }
        public void connect() {}
        public void disconnect() {}
        public boolean usingProxy() { return false; }
    }

    private static final String BASE = "https://github.com/ch1ppyone/shrek-extra-large-recomp/releases/download/v1.0.0/";
    private static final String ASSET = BASE + "Shrek-RU-patch.zip";

    private static void reject() throws IOException {
        try {
            ModRelease.RU.download(stage, percent -> true);
            throw new AssertionError("Unexpected success");
        } catch (IOException expected) {
            assert !expected.getMessage().contains("unlogged");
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
        File ru = new File(args[0]), hd = new File(args[1]), pal = new File(args[3]), hdPal = new File(args[4]);
        assert ModRelease.hd(false) == ModRelease.HD && ModRelease.hd(true) == ModRelease.HD_PAL;
        stage = new File(args[2], "download.part");
        for (ModRelease mod : ModRelease.values()) {
            File source;
            switch (mod) {
                case RU: source = ru; break;
                case RU_PAL: source = pal; break;
                case HD: source = hd; break;
                case HD_PAL: source = hdPal; break;
                default: throw new AssertionError(mod);
            }
            String asset = BASE + source.getName();
            if (mod == ModRelease.RU) new Response(asset, 302, REDIRECT, null);
            new Response(mod == ModRelease.RU ? REDIRECT : asset, 200, null, Files.newInputStream(source.toPath()));
            int[] seen = {-1};
            mod.download(stage, percent -> {
                assert percent > seen[0] && percent <= 100;
                seen[0] = percent;
                return true;
            });
            assert seen[0] == 100 && queue.isEmpty() && stage.length() == mod.size;
        }
        new Response(ASSET, 404, null, null);
        reject();
        for (String location : new String[]{"http://release-assets.githubusercontent.com/file",
                "https://release-assets.githubusercontent.com.evil.example/file", "https://api.github.com/retry",
                "https://evil@release-assets.githubusercontent.com/", "https://a.githubusercontent.com:8443/x"}) {
            new Response(ASSET, 302, location, null);
            reject();
        }
        new Response(ASSET, 302, REDIRECT, null);
        new Response(REDIRECT, 302, REDIRECT, null);
        reject();
        for (int length : new int[]{0, (int) ru.length(), (int) ru.length() + 1}) {
            new Response(ASSET, 200, null, new ByteArrayInputStream(new byte[length]));
            reject();
        }
        new Response(ASSET, 200, null, null);
        reject();
        System.out.println("PASS public v1.0.0 downloads, USA and PAL RU and HD streams, integrity and errors");
    }
}
