package dev.ch1ppy.extra;

import android.graphics.Bitmap;
import android.graphics.ColorSpace;
import android.graphics.ImageDecoder;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class HdPack {
    static final long LIMIT = 1L << 30;
    private static final long MAX_PNG = 256L << 20;
    private static final Pattern NAME = Pattern.compile(
            "[0-9a-f]{16}-(?:[0-689]|10|14)-([1-9][0-9]{0,3})x([1-9][0-9]{0,3})-(?:[1-9]|1[01])\\.png");

    private static void move(File from, File to) throws IOException {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE);
    }

    private static void discard(File dir) {
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) f.delete();
        dir.delete();
    }

    static boolean installed(File files) {
        File hd = new File(files, "hd"), old = new File(files, "hd.old");
        if (!hd.exists() && old.isDirectory()) old.renameTo(hd);
        return hd.isDirectory();
    }

    static void install(File files, File archive) throws IOException {
        File hd = new File(files, "hd"), old = new File(files, "hd.old"), stage = new File(files, "hd.part");
        discard(stage);
        if (!stage.mkdir()) throw new IOException("Не удалось создать временную папку текстур.");
        try {
            unpack(archive, stage);
            boolean replacing = installed(files);
            if (replacing) {
                discard(old);
                move(hd, old);
            } else if (old.exists()) {
                throw new IOException("Не удалось восстановить прежние текстуры.");
            }
            try {
                move(stage, hd);
            } catch (IOException e) {
                if (replacing) move(old, hd);
                throw e;
            }
            discard(old);
        } finally {
            discard(stage);
        }
    }

    private static void unpack(File archive, File stage) throws IOException {
        try (ZipFile zip = new ZipFile(archive)) {
            if (zip.size() == 0 || zip.size() > 16384) throw new IOException("Допустимо от 1 до 16 384 текстур.");
            File png = new File(stage, "texture.png");
            byte[] buffer = new byte[65536];
            long total = 0, pixels = 0;
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                Matcher m = NAME.matcher(name);
                if (!m.matches()) throw new IOException("В корне ZIP нужны только PNG с именами из GCN_TEXLOG.");
                int w = 4 * Integer.parseInt(m.group(1)), h = 4 * Integer.parseInt(m.group(2));
                if (w > 4096 || h > 4096 || entry.getSize() <= 0 || entry.getSize() > MAX_PNG)
                    throw new IOException("Лимит PNG — 4096 × 4096 и 256 МиБ.");
                total += entry.getSize();
                pixels += 4L * w * h;
                if (total > LIMIT || pixels > LIMIT) throw new IOException("Лимит распаковки — 1 ГиБ.");
                File out = new File(stage, name.substring(0, name.length() - 4) + ".rgba");
                if (!out.createNewFile()) throw new IOException("Повтор текстуры " + name);
                CRC32 crc = new CRC32();
                long count = 0;
                try (InputStream input = zip.getInputStream(entry); FileOutputStream tmp = new FileOutputStream(png)) {
                    int n;
                    while ((n = input.read(buffer)) != -1) {
                        count += n;
                        if (count > entry.getSize()) throw new IOException("Размер PNG превышает заявленный.");
                        crc.update(buffer, 0, n);
                        tmp.write(buffer, 0, n);
                    }
                }
                if (count != entry.getSize() || crc.getValue() != entry.getCrc())
                    throw new IOException("Повреждён PNG " + name);
                convert(png, out, w, h);
            }
            Files.delete(png.toPath());
        }
    }

    private static void convert(File png, File out, int w, int h) throws IOException {
        Bitmap bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(png), (decoder, info, source) -> {
            if (!"image/png".equals(info.getMimeType()) || info.isAnimated()
                    || info.getSize().getWidth() != w || info.getSize().getHeight() != h)
                throw new IllegalArgumentException("Нужен PNG " + w + " × " + h + " пикселей.");
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setUnpremultipliedRequired(true);
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
        });
        try (FileOutputStream stream = new FileOutputStream(out)) {
            int[] row = new int[w];
            byte[] rgba = new byte[4 * w];
            for (int y = 0; y < h; y++) {
                bitmap.getPixels(row, 0, w, 0, y, w, 1);
                int i = 0;
                for (int c : row) {
                    rgba[i++] = (byte)(c >> 16);
                    rgba[i++] = (byte)(c >> 8);
                    rgba[i++] = (byte)c;
                    rgba[i++] = (byte)(c >> 24);
                }
                stream.write(rgba);
            }
            stream.getFD().sync();
        } finally {
            bitmap.recycle();
        }
    }
}
