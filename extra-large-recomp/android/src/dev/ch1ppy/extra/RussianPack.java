package dev.ch1ppy.extra;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class RussianPack {
    static final long LIMIT = 100L << 20;

    // Manifest order. Only legacy local USA packs may also contain cinema.bin.
    private static final int BOOK_FILES = 12;
    private static final String[] FILES = {
        "english.lmp", "menus.lmp", "swamp.lmp", "common.lmp", "cathedral.lmp", "cindy.lmp",
        "dragonfest.lmp", "forest.lmp", "ipark.lmp", "motherg.lmp", "mountain.lmp", "sewers.lmp", "cinema.bin"
    };
    private static final int[] SIZES = {
        8192, 2404352, 9060352, 4055040, 12374016, 12021760, 11186176, 10809344, 9277440, 11845632, 10203136, 10989568
    };
    private static final int[] PAL_SIZES = {
        12288, 2392064, 9052160, 4050944, 12374016, 12001280, 11186176, 10838016, 9281536, 11845632, 10203136, 10993664
    };
    private static final String[] PAL_PACKS = {
        "7e11eab2012e98ef36f7cf2ccd830a1df8a261e3759ecb4e2c90ebce71d1ce33",
        "ac34c07f2a7ab185793b189c3ff92a81bf0bb76d0ebc8aab0eb56d19b63b3f79",
    };
    // Same whole-package digest as the desktop installer, including historical subsets.
    private static final String[] PACKS = {
        "15c9849f0e68d337f1f1ba236e98e27f70121d8295f4d95099f8f929ded09432", // 2 files, 17
        "8b13ff21dcdcfcc8670ec94cc1ef477051f6e4d2a3f41f4e6493eed1636a51af", // 3 files, 142
        "c27d5817c2fa1e936e4cac4b65b787d25629f42d33789e55ec97afedf9e01a03", // 12 files, book
        "c467d80d4dbccc7a551ba3568de16177df1a756516b44e01e81dee558df9f578", // 13 files, static
        "e0499e2e8aa0053fe66484401c182d5458b8ac82bea3c37fcb7e7a433b7ba813", // 3 files, turns
        "260e28d4d940abb230769335c11a1ebb13bd241d1c00badf5fd47143bbca7c7f", // 12 files, turns
        "ed940d8c444a97f2966f0d9cf6ae49bce3b9104be5050f3f4fae031a2b14abc7", // 13 files, turns
        "a5564e95ceccaa6001ac5caeae6d75fd18c6d66611378959f8af8b06c77ea04a", // 3 files, rim
        "d4ae878c44ce1d8228899ef1381938e536c38499a8b498f2f2792a55c4d2b5ed", // 12 files, rim
        "88f8772bb6bb5d76d63a2b908616ead858fdeb1ec490786f147085bcaeac30a2", // 13 files, rim
        "748399e2a7d438932f14d4a94eccf6fe8454d2554ec3bacf205be0f401fe5c8e", // 13 files, binding
        "b6962c460ff73c2697da21a858e48f0f0b490f119966efe9a1bec2234471c854", // 3 files, card
        "2fd1e9b5e5de1ff62c407e68bf333acc03854a2d60c046f2883fcb4cf2ce5dd2", // 12 files, card
        "41e4652551fab25da44c920d9d207abd315de2f5a90124cb85d669dcdfea772b", // 13 files, card
        "c7786eb059ecb3b19616bf2d743d0b8de8457cba72ffd431d9e6302fe2f801a1", // 3 files, save text
        "852d70452cf67fde013d78ceb6ee9f2739a4239e1604871b1d70cc85a7ef5e41", // 12 files, save text
        "e4983346b5e7735a9d98930224ead2194eb52342885ba407c291acc2fdcb9830", // 13 files, save text
        "d54c5d4ccf2f4b4d82556d1cd30117955628a2da42d1877cf4753b0559b808d7", // 13 files, printed text only
        "cf804eb534740767ae1b867771c07946d67dce4be0e2ee4b1557d29371a2eb47", // 3 files, vector font
        "8026f9bc97eeea21a272a73e832b5aa373447faebf6863b08aac0f4e5bdcc6cf", // 12 files, vector font
        "1c6c9c328acd3450b4c22ba5f39dfded1c0a803ac9d4987a984bdc0ce70291f3", // 13 files, vector font
        "f26f2bed031dc054f7c90de66bc18198f0b796b60f2d6aa5ca52ca96a83b1491", // 12 files, original logo and reflowed book
    };

    private static boolean validSize(int index, long bytes, boolean pal) {
        if (index < BOOK_FILES) return bytes == (pal ? PAL_SIZES : SIZES)[index];
        return bytes == 647900 || bytes == 4555588 || bytes == 6678833 || bytes == 6708275 || bytes == 6757511;
    }

    private static final String INVALID = "Выберите исходный ZIP перевода без изменений и дополнительных файлов.";

    private static boolean supported(int count, boolean pal) {
        return count == BOOK_FILES || (!pal && (count == 2 || count == 3 || count == FILES.length));
    }

    private static byte[] manifest(int count, boolean pal) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < Math.min(count, BOOK_FILES); i++)
            text.append(pal && i >= 2 ? "shrek/media_eng/" : "shrek/media/").append(FILES[i]).append('\n');
        return text.toString().getBytes(StandardCharsets.US_ASCII);
    }

    private static File previous(File dir) {
        return new File(dir.getParentFile(), dir.getName() + ".old");
    }

    private static boolean regular(File file, long size) {
        return Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS) && file.length() == size;
    }

    static boolean installed(File dir, boolean pal) { return fileCount(dir, pal) != 0; }

    private static synchronized int fileCount(File dir, boolean pal) {
        // A process exit between the two renames leaves only the previous package.
        if (!dir.exists()) {
            File old = previous(dir);
            if (Files.isDirectory(old.toPath(), LinkOption.NOFOLLOW_LINKS)) old.renameTo(dir);
        }
        if (!Files.isDirectory(dir.toPath(), LinkOption.NOFOLLOW_LINKS)) return 0;
        String[] files = dir.list();
        int count = files == null ? 0 : files.length - 1;
        if (!supported(count, pal)) return 0;
        for (int i = 0; i < count; i++) {
            File file = new File(dir, FILES[i]);
            if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)
                    || !validSize(i, file.length(), pal)) return 0;
        }
        return regular(new File(dir, "manifest.txt"), manifest(count, pal).length) ? count : 0;
    }

    // Bound actual inflated bytes even if ZIP metadata claims a smaller size.
    private static void transfer(InputStream input, OutputStream output, MessageDigest hash, int remaining) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        while (remaining > 0) {
            int n = input.read(buffer, 0, Math.min(buffer.length, remaining));
            if (n <= 0) throw new IOException(INVALID);
            if (hash != null) hash.update(buffer, 0, n);
            else output.write(buffer, 0, n);
            remaining -= n;
        }
        if (input.read() != -1) throw new IOException(INVALID);
    }

    static synchronized void verify(File dir, boolean pal) throws IOException {
        int count = fileCount(dir, pal);
        if (count == 0 || !Arrays.equals(manifest(count, pal), Files.readAllBytes(new File(dir, "manifest.txt").toPath())))
            throw new IOException(INVALID);
        String[] names = Arrays.copyOf(FILES, count);
        Arrays.sort(names);
        MessageDigest hash = DiscImage.digest("SHA-256");
        for (String name : names) {
            File file = new File(dir, name);
            int size = (int) file.length();
            hash.update(name.getBytes(StandardCharsets.US_ASCII));
            hash.update((byte) 0);
            hash.update(java.nio.ByteBuffer.allocate(4).putInt(size).array());
            try (InputStream input = new FileInputStream(file)) {
                transfer(input, null, hash, size);
            }
        }
        String digest = DiscImage.hex(hash.digest());
        if (!Arrays.asList(pal ? PAL_PACKS : PACKS).contains(digest)) throw new IOException(INVALID);
    }

    private static void discard(File dir) {
        if (!Files.isDirectory(dir.toPath(), LinkOption.NOFOLLOW_LINKS)) return;
        for (String file : FILES) new File(dir, file).delete();
        new File(dir, "manifest.txt").delete();
        dir.delete();
    }

    private static void move(File from, File to) throws IOException {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE);
    }

    // Publish a complete verified directory so a failed update cannot mix versions.
    private static synchronized void publish(File dir, File stage) throws IOException {
        File old = previous(dir);
        boolean replacing = dir.exists();
        if (replacing) {
            discard(old);
            move(dir, old);
        }
        try {
            move(stage, dir);
        } catch (IOException e) {
            if (replacing) move(old, dir);
            throw e;
        }
        discard(old);
    }

    static void install(File dir, File archive, boolean pal) throws IOException {
        if (archive.length() > LIMIT) throw new IOException("Файл слишком большой.");
        File stage = Files.createTempDirectory(dir.getParentFile().toPath(), "ru-").toFile();
        try {
            try (ZipFile zip = new ZipFile(archive)) {
                int count = zip.size();
                if (!supported(count, pal)) throw new IOException(INVALID);
                for (int i = 0; i < count; i++) {
                    String file = FILES[i];
                    ZipEntry entry = zip.getEntry(file);
                    if (entry == null || !file.equals(entry.getName()) ||
                            !validSize(i, entry.getSize(), pal))
                        throw new IOException(INVALID);
                    try (InputStream in = zip.getInputStream(entry);
                         OutputStream out = Files.newOutputStream(new File(stage, file).toPath())) {
                        transfer(in, out, null, (int) entry.getSize());
                    }
                }
                Files.write(new File(stage, "manifest.txt").toPath(), manifest(count, pal));
            }
            verify(stage, pal);
            publish(dir, stage);
        } finally {
            discard(stage);
        }
    }
}
