package dev.ch1ppy.extra;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.zip.ZipFile;

// Each regional build needs the matching native library, even before a disc is imported.
final class DiscLibrary {
    private final File root;
    private final boolean usa, europe;

    DiscLibrary(File root, String apk) throws IOException {
        this.root = root;
        try (ZipFile zip = new ZipFile(apk)) {
            usa = zip.getEntry("lib/arm64-v8a/libshrek.so") != null;
            europe = zip.getEntry("lib/arm64-v8a/libshrek_pal.so") != null;
        }
        if (!usa && !europe) throw new IOException("В APK отсутствуют библиотеки игры.");
        if (europe) Files.createDirectories(home(true).toPath());
    }

    static File home(File root, boolean pal) {
        return pal ? new File(root, "GS9P6S") : root;
    }

    File home(boolean pal) { return home(root, pal); }
    File disc(boolean pal) { return new File(home(pal), "game.iso"); }
    boolean supports(boolean pal) { return pal ? europe : usa; }
    boolean available(boolean pal) { return supports(pal) && disc(pal).isFile(); }

    boolean initialPal(boolean last) {
        if (available(last)) return last;
        if (available(!last)) return !last;
        return !usa;
    }

    boolean install(File stage) throws IOException {
        boolean pal = DiscImage.detectPal(stage);
        if (!supports(pal))
            throw new IOException(pal ? "В этом APK есть только США. Установите сборку с поддержкой Европы (GS9P6S)."
                                      : "В этом APK есть только Европа. Установите сборку с поддержкой США (GS9E6S).");
        Files.move(stage.toPath(), disc(pal).toPath(), StandardCopyOption.ATOMIC_MOVE);
        return pal;
    }
}
