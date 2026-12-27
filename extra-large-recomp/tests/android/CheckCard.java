package dev.ch1ppy.extra;

// From extra-large-recomp with a 512 KiB test card, no Android SDK needed.
// tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
// javac --release 8 -encoding UTF-8 -d "$tmp" android/src/dev/ch1ppy/extra/{DiscImage,SaveCard}.java tests/android/CheckCard.java
// java -ea -cp "$tmp" dev.ch1ppy.extra.CheckCard /path/to/test.raw "$tmp"

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;

public class CheckCard {
    static void reject(byte[] data) {
        try {
            SaveCard.read(new ByteArrayInputStream(data));
            throw new AssertionError("Invalid card accepted");
        } catch (IOException expected) {}
    }

    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory(new File(args[1]).toPath(), "fixture").toFile();
        byte[] initial = SaveCard.read(new File(args[0]));
        if (args.length > 2) {
            assert SaveCard.preview(new File(args[0])).equals(args[2]);
            System.out.println("PASS card preview " + args[2]);
        }
        reject(Arrays.copyOf(initial, 524287));
        reject(Arrays.copyOf(initial, 524289));
        for (int[] invalid : new int[][]{{34}, {100}, {8192,16384}, {24580,32772}}) {
            byte[] data = initial.clone();
            for (int offset : invalid) data[offset] ^= 1;
            reject(data);
        }
        File pal = new File(root, "GS9P6S");
        try (SaveCard save = new SaveCard(root, root, 1)) {
            save.backup();
            save.replace(initial);
            save.backup();
            File backup = SaveCard.history(root, 1).listFiles()[0];
            byte[] changed = initial.clone();
            changed[changed.length - 1] ^= 1;
            save.replace(changed);
            assert Arrays.equals(SaveCard.read(save.card), changed);
            save.restore(backup);
            assert Arrays.equals(SaveCard.read(save.card), initial);
            assert SaveCard.history(root, 1).listFiles().length == 2;
            Files.write(backup.toPath(), changed);
            try {
                save.restore(backup);
                throw new AssertionError("Accepted damaged backup");
            } catch (IOException expected) {}
            try {
                save.replace(changed);
                throw new AssertionError("Replaced without a valid backup");
            } catch (IOException expected) {}
            assert Arrays.equals(SaveCard.read(save.card), initial);
            try (SaveCard other = new SaveCard(root, pal, 1)) {
                throw new AssertionError("Concurrent access");
            } catch (IOException expected) {}
        }
        try (SaveCard other = new SaveCard(root, root, 2)) {
            assert !other.card.exists();
        }
        try (SaveCard other = new SaveCard(root, pal, 1)) {
            assert !other.card.exists();
            other.replace(initial);
            other.backup();
            assert SaveCard.history(pal, 1).listFiles().length == 1;
            assert SaveCard.history(root, 1).listFiles().length == 2;
        }
        System.out.println("PASS size, checksums, backup, restore, failed backup, global lock, independent slots and regions");
    }
}
