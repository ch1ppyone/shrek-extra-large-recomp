package dev.ch1ppy.extra;

// From extra-large-recomp with JDK 17 and a local overlay of 3 or 12 LMP files.
// If the 12-file overlay includes cinema.bin, also exercise the 13-file format.
// tmp=$(mktemp -d)
// javac --release 8 -encoding UTF-8 -d "$tmp" android/src/dev/ch1ppy/extra/{DiscImage,RussianPack}.java tests/android/CheckRussianPack.java
// java -ea -Xmx12m -cp "$tmp" dev.ch1ppy.extra.CheckRussianPack ../mods/ru "$tmp"
// Optionally append the 2-file overlay and then any previous 13-file overlays to test upgrades.

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class CheckRussianPack {
    private static byte[] read(File dir, String name) throws IOException {
        return Files.readAllBytes(new File(dir, name).toPath());
    }

    private static List<String> manifest(File source) throws IOException {
        return Files.readAllLines(new File(source, "manifest.txt").toPath());
    }

    private static void pack(File archive, File source, int count, String name, byte[] text, String... extras)
            throws IOException {
        List<String> files = manifest(source);
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(archive.toPath())))) {
            zip.setLevel(count == 13 ? 1 : 0);
            zip.putNextEntry(new ZipEntry(name));
            zip.write(text);
            for (int i = 1; i < count; i++) {
                String entry = i == 12 ? "cinema.bin" : new File(files.get(i)).getName();
                zip.putNextEntry(new ZipEntry(entry));
                Files.copy(new File(source, entry).toPath(), zip);
            }
            for (String extra : extras) zip.putNextEntry(new ZipEntry(extra));
        }
    }

    private static void pack(File archive, File source, int count) throws IOException {
        pack(archive, source, count, "english.lmp", read(source, "english.lmp"));
    }

    private static void check(File dir, File source, int count) throws IOException {
        assert RussianPack.installed(dir, false);
        RussianPack.verify(dir, false);
        assert dir.list().length == count + 1;
        assert manifest(dir).equals(manifest(source).subList(0, Math.min(count, 12)));
        assert new File(dir, "cinema.bin").isFile() == (count == 13);
        assert Arrays.equals(read(dir, "english.lmp"), read(source, "english.lmp"));
    }

    private static void reject(File dir, File archive, File unchanged, int count) throws IOException {
        try {
            RussianPack.install(dir, archive, false);
            throw new AssertionError("Unexpected install");
        } catch (IOException expected) {}
        check(dir, unchanged, count);
    }

    private static void rejectLaunch(File dir) throws IOException {
        try {
            RussianPack.verify(dir, false);
            throw new AssertionError("Unexpected verification");
        } catch (IOException expected) {}
    }

    private static void flipLastByte(File file) throws IOException {
        try (RandomAccessFile data = new RandomAccessFile(file, "rw")) {
            data.seek(data.length() - 1);
            int b = data.read();
            data.seek(data.length() - 1);
            data.write(b ^ 1);
        }
    }

    private static void rejectCorruption(File dir, File archive, File source, int count, String name)
            throws IOException {
        File file = new File(dir, name);
        flipLastByte(file);
        rejectLaunch(dir);
        pack(archive, dir, count);
        flipLastByte(file);
        reject(dir, archive, source, count);
    }

    public static void main(String[] args) throws IOException {
        File source = new File(args[0]);
        int count = manifest(source).size();
        assert count == 3 || count == 12;
        File work = Files.createTempDirectory(new File(args[1]).toPath(), "fixture").toFile();
        File dir = new File(work, "ru"), archive = new File(work, "pack.zip");
        File previous = new File(work, "ru.old");
        byte[] text = read(source, "english.lmp");
        assert !RussianPack.installed(dir, false);
        pack(archive, source, 3);
        if (args.length >= 3) {
            File legacy = new File(args[2]);
            assert !Arrays.equals(text, read(legacy, "english.lmp"));
            Files.createDirectory(dir.toPath());
            for (String file : new String[]{"english.lmp", "menus.lmp", "manifest.txt"})
                Files.copy(new File(legacy, file).toPath(), new File(dir, file).toPath());
            check(dir, legacy, 2);
            Files.createDirectory(previous.toPath());
            File blocker = new File(previous, "unrelated");
            Files.createFile(blocker.toPath());
            reject(dir, archive, legacy, 2);
            Files.delete(blocker.toPath());
            Files.delete(previous.toPath());
            RussianPack.install(dir, archive, false);
            check(dir, source, 3);
            pack(archive, source, 3, "english.lmp", read(legacy, "english.lmp"));
            reject(dir, archive, source, 3);
            pack(archive, legacy, 2);
            RussianPack.install(dir, archive, false);
            check(dir, legacy, 2);
            pack(archive, source, 3);
            System.out.println("PASS existing installation, failed update, upgrade and downgrade 2/3");
        }
        RussianPack.install(dir, archive, false);
        check(dir, source, 3);
        pack(archive, source, 3, "../english.lmp", text);
        reject(dir, archive, source, 3);
        assert !new File(work, "english.lmp").exists();
        pack(archive, source, 3, "english.lmp", text, "manifest.txt");
        reject(dir, archive, source, 3);
        pack(archive, source, 2);
        reject(dir, archive, source, 3);
        pack(archive, source, 3, "english.lmp", new byte[10]);
        reject(dir, archive, source, 3);
        byte[] corrupt = text.clone();
        corrupt[15] ^= 1;
        pack(archive, source, 3, "english.lmp", corrupt);
        reject(dir, archive, source, 3);

        if (count == 12) {
            pack(archive, source, 11);
            reject(dir, archive, source, 3);
            pack(archive, source, 12);
            assert archive.length() < RussianPack.LIMIT;
            RussianPack.install(dir, archive, false);
            check(dir, source, 12);
            pack(archive, source, 3);
            RussianPack.install(dir, archive, false);
            check(dir, source, 3);
            assert !new File(dir, "common.lmp").exists();
            pack(archive, source, 12);
            RussianPack.install(dir, archive, false);
            check(dir, source, 12);
            System.out.println("PASS full book install, missing chapter, upgrade and downgrade 3/12");
            if (new File(source, "cinema.bin").isFile()) {
                rejectCorruption(dir, archive, source, 12, "sewers.lmp");
                pack(archive, source, 12, "english.lmp", read(source, "english.lmp"), "cinema.bin");
                reject(dir, archive, source, 12);
                for (int version : new int[]{13, 12, 13}) {
                    pack(archive, source, version);
                    assert archive.length() < RussianPack.LIMIT;
                    RussianPack.install(dir, archive, false);
                    check(dir, source, version);
                }
                count = 13;
                for (int version = 3; version < args.length; version++) {
                    File old = new File(args[version]);
                    pack(archive, old, 13);
                    RussianPack.install(dir, archive, false);
                    check(dir, old, count);
                    // The preceding pack has the same strings and different book masks.
                    // Mix in the two-file edition's strings, which never shipped with a full book.
                    byte[] incompatible = read(new File(args[2]), "english.lmp");
                    Files.write(new File(dir, "english.lmp").toPath(), incompatible);
                    rejectLaunch(dir);
                    Files.write(new File(dir, "english.lmp").toPath(), read(old, "english.lmp"));
                    pack(archive, old, count, "english.lmp", incompatible);
                    reject(dir, archive, old, count);
                    pack(archive, source, count);
                    RussianPack.install(dir, archive, false);
                    check(dir, source, count);
                    assert Arrays.equals(read(dir, "cinema.bin"), read(source, "cinema.bin"));
                    System.out.println("PASS previous 13-file pack, mixed edition rejected, new pack restored");
                }
                System.out.println("PASS upgrade and downgrade 12/13, cinema.bin outside disc manifest");
            }
        }

        // Simulate process death between the two directory renames.
        Files.move(dir.toPath(), previous.toPath());
        check(dir, source, count);
        File extra = new File(dir, "extra");
        Files.createFile(extra.toPath());
        rejectLaunch(dir);
        Files.delete(extra.toPath());
        String last = count == 13 ? "cinema.bin" : new File(manifest(dir).get(count - 1)).getName();
        rejectCorruption(dir, archive, source, count, last);
        flipLastByte(new File(dir, "manifest.txt"));
        rejectLaunch(dir);
        flipLastByte(new File(dir, "manifest.txt"));
        Files.write(new File(dir, "english.lmp").toPath(), corrupt);
        rejectLaunch(dir);
        // A successful run must leave no staging directories or large local fixtures behind.
        for (String file : manifest(dir)) Files.delete(new File(dir, new File(file).getName()).toPath());
        Files.deleteIfExists(new File(dir, "cinema.bin").toPath());
        Files.delete(new File(dir, "manifest.txt").toPath());
        Files.delete(dir.toPath());
        Files.delete(archive.toPath());
        Files.delete(work.toPath());
        System.out.println("PASS recovery, manifest, traversal, extra or mixed files, size, SHA-256, pre-launch verification");
    }
}
