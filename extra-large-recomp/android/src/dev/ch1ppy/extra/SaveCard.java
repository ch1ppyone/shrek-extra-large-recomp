package dev.ch1ppy.extra;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

final class SaveCard implements AutoCloseable {
    private static final int SIZE = 524288;
    private final FileChannel lock;
    final File card;

    // A single app-wide lock also blocks a quick relaunch into the other regional process.
    SaveCard(File root, File home, int slot) throws IOException {
        card = new File(home, "saves/slot" + slot + "/memcard_a.raw");
        lock = FileChannel.open(new File(root, "card.lock").toPath(),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        try {
            if (lock.tryLock() != null) return;
        } catch (OverlappingFileLockException ignored) {
            // Another picker in this process owns the session.
        } catch (IOException e) {
            lock.close();
            throw e;
        }
        lock.close();
        throw new IOException("Сначала выйдите из игры и завершите перенос карты.");
    }

    @Override public void close() throws IOException { lock.close(); }

    static File history(File files, int slot) {
        return new File(files, "saves/slot" + slot + "/backups");
    }

    private static boolean valid(ByteBuffer data, int offset, int size, int check) {
        int sum = 0;
        for (int i = offset; i < offset + size; i += 2) sum += data.getShort(i) & 65535;
        int inverse = size / 2 * 65535 - sum;
        return (sum & 65535) % 65535 == (data.getShort(check) & 65535)
                && (inverse & 65535) % 65535 == (data.getShort(check + 2) & 65535);
    }

    // A card has two directories. Ignore stale entries in the older copy,
    // including across the 16-bit update counter wrap.
    private static int directory(ByteBuffer b) {
        boolean a = valid(b, 8192, 8188, 16380);
        boolean c = valid(b, 16384, 8188, 24572);
        if (!a) return c ? 16384 : 0;
        return c && (short)(b.getShort(24570) - b.getShort(16378)) > 0 ? 16384 : 8192;
    }

    static String preview(File card) {
        if (!card.isFile()) return "";
        byte[] data;
        try {
            data = read(card);
        } catch (IOException e) {
            return "";  // Import and recovery must still be available.
        }
        ByteBuffer b = ByteBuffer.wrap(data);
        int start = directory(b);
        String glyphs = "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ-.! ";
        String slots = "A\u00c0B\u00c1\u00c4E'\u00df\u00c7\u00c8\u00c9K\u00caMHO\u00d1PCTY\u00d3X\u00d6"
                + "\u00d9\u00da\u00db\u00dc\u0091\u00c5$\u00a1\u00bf-.! ";
        for (int p = start; p < start + 127 * 64; p += 64) {
            if ((b.getInt(p) != 0x47533945 && b.getInt(p) != 0x47533950) || b.getShort(p+4) != 0x3653 ||
                b.getShort(p+56) != 1 || b.getInt(p+60) != 0) continue;
            int base = b.getShort(p+54) * 8192;
            if (base < 5*8192 || base >= data.length) continue;
            String title = new String(data, base, 32, java.nio.charset.Charset.forName("windows-1251"));
            if (!title.equals("SHREK RAZMER XL\0ШРЕК РАЗМЕР XL\0\0")) continue;
            StringBuilder name = new StringBuilder();
            for (int i = 0; i < 13; i++) {
                int code = data[p+8+i] & 255;
                int index = slots.indexOf(code);
                if (index < 0 || data[base+32+i] != data[p+8+i]) break;
                name.append(glyphs.charAt(index));
            }
            if (name.length() != 0 && data[p+8+name.length()] == 0)
                return title.substring(16, 30) + " · " + name;
        }
        return "";
    }

    static byte[] read(InputStream stream) throws IOException {
        if (stream == null) throw new IOException("Файл недоступен.");
        byte[] bytes = new byte[SIZE];
        try {
            new DataInputStream(stream).readFully(bytes);
            if (stream.read() != -1) throw new java.io.EOFException();
        } catch (java.io.EOFException e) {
            throw new IOException("Нужна карта GameCube .raw размером 512 КиБ.");
        }
        ByteBuffer b = ByteBuffer.wrap(bytes);
        if (b.getShort(34) != 4 || !valid(b, 0, 508, 508)
                || directory(b) == 0
                || !(valid(b, 24580, 8188, 24576) || valid(b, 32772, 8188, 32768)))
            throw new IOException("Повреждён заголовок, каталог или таблица блоков карты.");
        return bytes;
    }

    static byte[] read(File file) throws IOException {
        if (Files.isSymbolicLink(file.toPath()) || !file.isFile()) throw new IOException("Карта недоступна.");
        try (FileInputStream in = new FileInputStream(file)) { return read(in); }
    }

    private static void write(File target, byte[] bytes) throws IOException {
        File parent = target.getParentFile();
        Files.createDirectories(parent.toPath());
        File tmp = File.createTempFile("card-", ".part", parent);
        try {
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(bytes);
                out.getFD().sync();
            }
            if (!Arrays.equals(bytes, read(tmp))) throw new IOException("Не удалось проверить запись.");
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE);
        } finally {
            tmp.delete();
        }
    }

    private static String name(byte[] bytes) {
        return DiscImage.hex(DiscImage.digest("SHA-256").digest(bytes)) + ".raw";
    }

    void backup() throws IOException {
        if (Files.notExists(card.toPath()) && !Files.isSymbolicLink(card.toPath())) return;
        byte[] bytes = read(card);
        File dest = new File(card.getParentFile(), "backups/" + name(bytes));
        if (!dest.exists()) write(dest, bytes);
        else if (!Arrays.equals(bytes, read(dest))) throw new IOException("Резервная копия повреждена.");
    }

    void restore(File source) throws IOException {
        byte[] bytes = read(source);
        if (!name(bytes).equals(source.getName())) throw new IOException("SHA-256 копии не совпадает.");
        replace(bytes);
    }

    void replace(byte[] verified) throws IOException {
        backup();
        write(card, verified);
    }
}
