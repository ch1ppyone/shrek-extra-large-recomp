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
    private static final String DOL = "ee002e65d380f4ecfc9e1494487ec44f819ebec1";
    private final RandomAccessFile file;
    private int block;
    private int[] map;

    static void verify(File path) throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(path, "r")) {
            new DiscImage(file);
        }
    }

    DiscImage(RandomAccessFile file) throws IOException {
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
            if (file.length() != 0x8000 + (long)stored * block)
                throw new IOException("Размер CISO не совпадает с таблицей блоков.");
        }
        ByteBuffer header = read(0, 0x440);
        if (!Arrays.equals(Arrays.copyOf(header.array(), 6), new byte[]{'G','S','9','E','6','S'})
                || header.getInt(0x1c) != 0xc2339f3d)
            throw new IOException("Выберите ISO или CISO американской версии GS9E6S.");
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
        if (end != 3966368 || !DOL.equals(hex(digest("SHA-1").digest(read(offset, (int)end).array()))))
            throw new IOException("Версия main.dol не совпадает с GS9E6S. Выберите исходный диск.");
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
