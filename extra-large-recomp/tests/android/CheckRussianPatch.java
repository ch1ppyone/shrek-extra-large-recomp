package dev.ch1ppy.extra;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;

public class CheckRussianPatch {
    private static void reject(File disc, File patch, File tmp) throws IOException {
        int count = tmp.list().length;
        try {
            RussianPatch.apply(disc, patch, tmp);
            throw new AssertionError("Unexpected patch success");
        } catch (IOException expected) {
            if (count != tmp.list().length) throw new AssertionError("Left a partial ZIP");
            System.out.println("Rejected: " + expected.getMessage());
        }
    }

    public static void main(String[] args) throws IOException {
        File disc = new File(args[0]), patch = new File(args[1]), tmp = new File(args[2]);
        if (!RussianPatch.isPatch(patch)) throw new AssertionError("Expected the release patch");
        File local = RussianPatch.apply(disc, patch, tmp);
        File target = new File(tmp, "ru");
        try {
            if (RussianPatch.isPatch(local)) throw new AssertionError("Full pack treated as a patch");
            RussianPack.install(target, local);
            RussianPack.verify(target);
            System.out.println("Verified pack (" + local.length() + " bytes) from " + disc.getName());
        } finally {
            Files.delete(local.toPath());
        }
        byte[] bytes = Files.readAllBytes(patch.toPath());
        bytes[bytes.length / 2] ^= 1;
        File invalid = new File(tmp, "invalid.zip");
        Files.write(invalid.toPath(), bytes);
        if (RussianPatch.isPatch(invalid)) throw new AssertionError("Modified patch accepted");
        reject(disc, invalid, tmp);
        reject(invalid, patch, tmp);
        if (args.length > 3) reject(new File(args[3]), patch, tmp);
        RussianPack.verify(target);
        if (target.list().length != 14) throw new AssertionError(Arrays.toString(target.list()));
    }
}
