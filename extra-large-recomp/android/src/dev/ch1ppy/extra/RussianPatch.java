package dev.ch1ppy.extra;

import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

final class RussianPatch {
    static final long LIMIT = 8L << 20;
    static final String PATCH_SHA256 = "42f9aba1fd6848bdfdf76a9a987b373f5605cff0df11c4a5478696f5f618fa7c";
    static final String PAL_PATCH_SHA256 = "871f574712ab7d82c4edf277a75183cbbb1a084fe6d7b8425c85a419aa5b390d";
    private static final String LOCAL_PATCH_SHA256 = "d6504ba4d6c6bb285063bb5f4eaa9c96188f2557ec0d37efb473494c3e4b56cc";
    private static final String LOCAL_PAL_PATCH_SHA256 = "7698e30465fcb2d32fc01aff3a66fff7855ff8cf837b93faca4a9d931b2377a9";
    private static final String FST_SHA256 = "ef95d5e1b895c4d4805edd7ab9cc46af7d8cb2ed61d6627c5a2a7c707adb9499";
    private static final String PAL_FST_SHA256 = "da7fc45e53607a29474c3522b95214ee853feb05eac1ce4ed5f097eb558ead89";
    private static final String INVALID = "Выберите актуальный Shrek-RU-patch.zip без изменений.";
    private static final String PAL_INVALID = "Выберите актуальный Shrek-RU-PAL-patch.zip без изменений.";
    private static final String MISMATCH = "Не удалось точно восстановить перевод. Проверьте версию zlib.";

    private static byte[] hash(byte[] data) {
        return DiscImage.digest("SHA-256").digest(data);
    }

    private static byte[] verifiedBytes(File patch, boolean pal) throws IOException {
        long length = patch.length();
        if (length > LIMIT) return null;
        byte[] bytes = new byte[(int) length];
        try (DataInputStream in = new DataInputStream(Files.newInputStream(patch.toPath()))) {
            in.readFully(bytes);
            if (in.read() != -1) return null;
        }
        String digest = DiscImage.hex(hash(bytes));
        if (digest.equals(pal ? PAL_PATCH_SHA256 : PATCH_SHA256)) return bytes;
        return digest.equals(pal ? LOCAL_PAL_PATCH_SHA256 : LOCAL_PATCH_SHA256) ? bytes : null;
    }

    static boolean isPatch(File patch, boolean pal) throws IOException {
        return verifiedBytes(patch, pal) != null;
    }

    // Delta lengths and offsets come from the pinned ZIP. Verify the disc bytes
    // before using any of the directory fields in the original LMP.
    private static byte[] rebuild(DiscImage disc, DataInputStream delta, String sourceError) throws IOException {
        ByteBuffer raw = disc.read(delta.readInt(), delta.readInt());
        byte[] before = new byte[32], after = new byte[32];
        delta.readFully(before);
        delta.readFully(after);
        if (!Arrays.equals(hash(raw.array()), before)) throw new IOException(sourceError);
        byte[] mask = new byte[64 * 1024];
        for (int i = delta.readInt(); i > 0; i--) {
            int field = delta.readInt(), start = delta.readInt(), end = delta.readInt(), length = delta.readInt();
            int old = raw.getInt(field), size = raw.getInt(field + 4), packed = raw.getInt(field + 8);
            byte[] data = new byte[Math.max(size, length) + 1];
            Inflater inflate = new Inflater();
            try {
                inflate.setInput(raw.array(), old, packed);
                int pos = 0;
                while (!inflate.finished()) {
                    int n = inflate.inflate(data, pos, data.length - pos);
                    if (n == 0 && !inflate.finished()) throw new IOException(sourceError);
                    pos += n;
                }
                if (pos != size) throw new IOException(sourceError);
            } catch (DataFormatException e) {
                throw new IOException(sourceError, e);
            } finally {
                inflate.end();
            }
            for (int pos = 0; pos < length; pos += mask.length) {
                int n = Math.min(mask.length, length - pos);
                delta.readFully(mask, 0, n);
                for (int j = 0; j < n; j++) data[pos + j] ^= mask[j];
            }
            CRC32 crc = new CRC32();
            crc.update(data, 0, length);
            Deflater compress = new Deflater(9);
            try {
                compress.setInput(data, 0, length);
                compress.finish();
                int pos = start;
                while (!compress.finished()) {
                    int n = compress.deflate(raw.array(), pos, end - pos);
                    if (n == 0 && !compress.finished()) throw new IOException(MISMATCH);
                    pos += n;
                }
                Arrays.fill(raw.array(), pos, end, (byte) 0xa5);
                raw.position(field);
                raw.putInt(start).putInt(length).putInt(pos - start).putInt(1).putInt(~(int) crc.getValue());
            } finally {
                compress.end();
            }
        }
        if (delta.read() != -1 || !Arrays.equals(hash(raw.array()), after)) throw new IOException(MISMATCH);
        return raw.array();
    }

    private static void writePack(DiscImage disc, byte[] bytes, File file, boolean pal) throws IOException {
        ByteBuffer range = disc.read(0x424, 8);
        int size = pal ? 2720 : 1088;
        String sourceError = pal ? "Данные диска не совпадают с GS9P6S." : "Данные диска не совпадают с GS9E6S.";
        if (range.getInt() != 0x20440 || range.getInt() != size ||
                !(pal ? PAL_FST_SHA256 : FST_SHA256).equals(DiscImage.hex(hash(disc.read(0x20440, size).array()))))
            throw new IOException(sourceError);
        try (ZipInputStream patch = new ZipInputStream(new ByteArrayInputStream(bytes));
             ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(file.toPath())))) {
            out.setLevel(1);
            DataInputStream delta = new DataInputStream(patch);
            for (ZipEntry entry; (entry = patch.getNextEntry()) != null; ) {
                String name = entry.getName();
                if (!name.endsWith(".lmp.delta")) throw new IOException(pal ? PAL_INVALID : INVALID);
                out.putNextEntry(new ZipEntry(name.substring(0, name.length() - ".delta".length())));
                out.write(rebuild(disc, delta, sourceError));
                out.closeEntry();
            }
        }
    }

    static File apply(File image, File patch, File tempDir, boolean pal) throws IOException {
        byte[] bytes = verifiedBytes(patch, pal);
        if (bytes == null) throw new IOException(pal ? PAL_INVALID : INVALID);
        File result = File.createTempFile("ru-", ".zip", tempDir);
        boolean complete = false;
        try {
            try (RandomAccessFile file = new RandomAccessFile(image, "r")) {
                writePack(new DiscImage(file, pal), bytes, result, pal);
            }
            complete = true;
            return result;
        } finally {
            if (!complete) Files.deleteIfExists(result.toPath());
        }
    }
}
