package dev.ch1ppy.extra;

// From extra-large-recomp with JDK 17, ANDROID_HOME and a disposable emulator in ANDROID_SERIAL.
// This does not open the game or use its private storage.
// set -eu
// sdk=${ANDROID_HOME:?}; export PATH="$sdk/platform-tools:$sdk/build-tools/36.0.0:$PATH"
// : "${ANDROID_SERIAL:?set ANDROID_SERIAL to an emulator}"; jar="$sdk/platforms/android-36/android.jar"
// tmp=$(mktemp -d); remote=$(adb shell mktemp -d /data/local/tmp/shrek-hd.XXXXXX)
// trap 'rm -rf "$tmp"; adb shell rm -rf "$remote"' EXIT
// javac --release 8 -encoding UTF-8 -cp "$jar" -d "$tmp" android/src/dev/ch1ppy/extra/HdPack.java tests/android/CheckHd.java
// d8 --min-api 28 --lib "$jar" --output "$tmp/hd.jar" "$tmp"/dev/ch1ppy/extra/*.class
// adb push "$tmp/hd.jar" "$remote/hd.jar"
// adb shell "cd '$remote' && chmod 444 hd.jar && CLASSPATH='$remote/hd.jar' app_process /system/bin dev.ch1ppy.extra.CheckHd"

import android.graphics.Bitmap;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class CheckHd {
    static final String NAME = "1234567890abcdef-14-2x1-1", ENTRY = NAME + ".png";
    static final File dir = new File("files"), zip = new File("image.zip"), rgba = new File(dir, "hd/" + NAME + ".rgba");

    static void pack(String... names) throws IOException {
        Bitmap image = Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888);
        image.eraseColor(0x55cc6633);
        try (ZipOutputStream output = new ZipOutputStream(new FileOutputStream(zip))) {
            for (String n : names) {
                output.putNextEntry(new ZipEntry(n));
                if (!image.compress(Bitmap.CompressFormat.PNG, 100, output)) throw new AssertionError();
                output.closeEntry();
            }
        }
        image.recycle();
    }

    static void verify() throws IOException {
        byte[] bytes = Files.readAllBytes(rgba.toPath());
        if (bytes.length != 128) throw new AssertionError("Wrong size");
        for (int i = 0; i < bytes.length; i += 4) {
            if ((bytes[i] & 255) != 204 || (bytes[i+1] & 255) != 102 || bytes[i+2] != 51 || bytes[i+3] != 85)
                throw new AssertionError("Wrong RGBA pixels");
        }
    }

    static void reject(String test) throws IOException {
        try {
            HdPack.install(dir, zip);
            throw new AssertionError("Accepted " + test);
        } catch (IOException | IllegalArgumentException expected) {
            System.out.println("PASS rejected " + test);
        }
        verify();
        if (new File(dir, "hd.part").exists()) throw new AssertionError("Staging not cleaned");
    }

    public static void main(String[] args) throws Exception {
        if (!dir.mkdir() || zip.exists()) throw new AssertionError("Use an empty directory");
        pack(ENTRY);
        HdPack.install(dir, zip);
        verify();
        System.out.println("PASS 8x4 0x55cc6633 ARGB to cc663355 RGBA");
        HdPack.install(dir, zip);
        verify();
        if (!new File(dir, "hd").renameTo(new File(dir, "hd.old")) || !HdPack.installed(dir))
            throw new AssertionError("Recovery failed");
        verify();
        System.out.println("PASS replace and interrupted transaction recovery");
        pack();
        reject("empty ZIP");
        pack("../" + ENTRY);
        reject("directory traversal");
        pack(ENTRY.replace("2x1", "3x1"));
        reject("dimensions");
        pack(ENTRY.replace("2x1", "1025x1"));
        reject("limit");
        pack(ENTRY.replace("-14-", "-99-"));
        reject("unknown GX format");

        // ZipOutputStream itself checks names, so introduce the duplicate after closing.
        pack(ENTRY, "2" + ENTRY.substring(1));
        byte[] data = Files.readAllBytes(zip.toPath());
        for (int i = 0; i < data.length - 5; i++) {
            if (data[i]=='2' && data[i+1]=='2' && data[i+2]=='3' && data[i+3]=='4' && data[i+4]=='5')
                data[i] = '1';
        }
        Files.write(zip.toPath(), data);
        reject("duplicate ZIP entries");
        pack(ENTRY);
        data = Files.readAllBytes(zip.toPath());
        for (int i = 0; i < data.length - 16; i++) {
            if (data[i]=='P' && data[i+1]=='K' && data[i+2]==1 && data[i+3]==2) data[i+16]++;
        }
        Files.write(zip.toPath(), data);
        reject("CRC mismatch");
    }
}
