package dev.ch1ppy.extra;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;

public class CheckRussianPatch {
    private static void reject(File disc, File patch, File tmp, boolean pal) throws IOException {
        int count = tmp.list().length;
        try {
            RussianPatch.apply(disc, patch, tmp, pal);
            throw new AssertionError("Unexpected patch success");
        } catch (IOException expected) {
            if (count != tmp.list().length) throw new AssertionError("Left a partial ZIP");
            System.out.println("Rejected: " + expected.getMessage());
        }
    }

    public static void main(String[] args) throws IOException {
        boolean pal = args[0].equals("--pal");
        if (pal) args = Arrays.copyOfRange(args, 1, args.length);
        File disc = new File(args[0]), patch = new File(args[1]), tmp = new File(args[2]);
        if (!RussianPatch.isPatch(patch, pal)) throw new AssertionError("Expected the release patch");
        reject(disc, patch, tmp, !pal);
        File local = RussianPatch.apply(disc, patch, tmp, pal);
        File target = new File(tmp, "ru");
        try {
            if (RussianPatch.isPatch(local, pal)) throw new AssertionError("Full pack treated as a patch");
            try {
                RussianPack.install(target, local, !pal);
                throw new AssertionError("Wrong-region pack accepted");
            } catch (IOException expected) {}
            RussianPack.install(target, local, pal);
            RussianPack.verify(target, pal);
            if (RussianPack.installed(target, !pal)) throw new AssertionError("Wrong-region installation accepted");
            System.out.println("Verified pack (" + local.length() + " bytes) from " + disc.getName());
        } finally {
            Files.delete(local.toPath());
        }
        byte[] bytes = Files.readAllBytes(patch.toPath());
        bytes[bytes.length / 2] ^= 1;
        File invalid = new File(tmp, "invalid.zip");
        Files.write(invalid.toPath(), bytes);
        if (RussianPatch.isPatch(invalid, pal)) throw new AssertionError("Modified patch accepted");
        reject(disc, invalid, tmp, pal);
        reject(invalid, patch, tmp, pal);
        if (args.length > 3) reject(new File(args[3]), patch, tmp, pal);
        RussianPack.verify(target, pal);
        if (target.list().length != 13 || new File(target, "cinema.bin").exists())
            throw new AssertionError(Arrays.toString(target.list()));
    }
}
