package dev.ch1ppy.extra;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

final class DiscImage {
    private static final long DISC_SIZE = 1459978240L;
    private static final String USA_DOL = "ee002e65d380f4ecfc9e1494487ec44f819ebec1";
    private static final String PAL_DOL = "11735321a44712d68279ee004effc1ab125bf8e0";
    private final RandomAccessFile file;
    private int block;
    private int[] map;

    static void verify(File path) throws IOException { verify(path, false); }

    static void verify(File path, boolean pal) throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(path, "r")) {
            new DiscImage(file, pal);
        }
    }

    DiscImage(RandomAccessFile file) throws IOException { this(file, false); }

    private DiscImage(RandomAccessFile file, boolean pal) throws IOException {
        this.file = file;
        if (file.length() < 0x8000) throw new IOException("Образ слишком короткий.");
        if (file.readInt() == 0x4349534f) {
            block = Integer.reverseBytes(file.readInt());
            byte[] flags = new byte[0x8000 - 8];
            file.readFully(flags);
            if (block < 65536 || block > 33554432 || Integer.bitCount(block) != 1)
                throw new IOException("Неверный размер блока CISO.");
            map = new int[flags.length];
            int stored = 0;
            for (int i = 0; i < flags.length; i++) {
                if (flags[i] != 0 && flags[i] != 1) throw new IOException("Повреждена таблица CISO.");
                map[i] = flags[i] == 1 ? stored++ : -1;
            }
            long end = 0x8000 + (long)stored * block;
            // NKit v2 metadata follows the last CISO block and is outside guest data.
            if (file.length() == end + 0x240) {
                file.seek(end);
                if (file.readLong() != 0x4e4b495420207632L) // NKIT  v2
                    throw new IOException("Повреждена таблица CISO.");
                file.seek(end + 12);
                if (file.readLong() != DISC_SIZE) throw new IOException("Повреждена таблица CISO.");
            } else if (file.length() != end) {
                throw new IOException("Размер CISO не совпадает с таблицей блоков.");
            }
        }
        ByteBuffer header = read(0, 0x440);
        if (!Arrays.equals(Arrays.copyOf(header.array(), 6), (pal ? "GS9P6S" : "GS9E6S").getBytes(java.nio.charset.StandardCharsets.US_ASCII))
                || header.getInt(0x1c) != 0xc2339f3d)
            throw new IOException(pal ? "Выберите ISO или CISO европейской версии GS9P6S." : "Выберите ISO или CISO американской версии GS9E6S.");
        if (block == 0 && file.length() != DISC_SIZE)
            throw new IOException("Нужен полный образ ISO на 1 459 978 240 байт.");
        long offset = Integer.toUnsignedLong(header.getInt(0x420));
        // Hash the same main.dol range as gcn-recomp/recomp/extract_dol.py.
        ByteBuffer dol = read(offset, 256);
        long end = 0;
        for (int i = 0; i < 72; i += 4) {
            long length = Integer.toUnsignedLong(dol.getInt(0x90 + i));
            if (length != 0) end = Math.max(end, Integer.toUnsignedLong(dol.getInt(i)) + length);
        }
        if (end != (pal ? 3936640 : 3966368) || !(pal ? PAL_DOL : USA_DOL).equals(hex(digest("SHA-1").digest(read(offset, (int)end).array()))))
            throw new IOException(pal ? "Версия main.dol не совпадает с GS9P6S. Выберите исходный диск." : "Версия main.dol не совпадает с GS9E6S. Выберите исходный диск.");
    }

    ByteBuffer read(long offset, int count) throws IOException {
        if (offset < 0 || count < 0 || offset > DISC_SIZE - count) throw new IOException("Смещение выходит за пределы диска.");
        byte[] bytes = new byte[count];
        for (int done = 0; done < count; ) {
            int length = count - done;
            long source = offset;
            if (block != 0) {
                int index = map[(int)(offset / block)], inside = (int)(offset % block);
                length = Math.min(length, block - inside);
                source = index < 0 ? -1 : 0x8000 + (long)index * block + inside;
            }
            if (source >= 0) {
                file.seek(source);
                file.readFully(bytes, done, length);
            }
            offset += length;
            done += length;
        }
        return ByteBuffer.wrap(bytes);
    }

    static MessageDigest digest(String name) {
        try { return MessageDigest.getInstance(name); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    static String hex(byte[] digest) {
        StringBuilder text = new StringBuilder();
        for (byte b : digest) text.append(String.format("%02x", b & 255));
        return text.toString();
    }
}
