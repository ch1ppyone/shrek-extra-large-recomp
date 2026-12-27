package dev.ch1ppy.extra;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

// Arguments: USA image, European image, dual APK, USA APK, European APK.
// Allow 3 GB for temporary copies. No native libraries are executed.
public final class CheckDiscLibrary {
    private static void reject(DiscLibrary library, File stage, String detail) throws IOException {
        try {
            library.install(stage);
            throw new AssertionError("Unexpected import success");
        } catch (IOException expected) {
            assert expected.getMessage().contains(detail);
            assert stage.isFile();
        }
    }

    public static void main(String[] args) throws IOException {
        File root = Files.createTempDirectory("disc-library-").toFile();
        DiscLibrary both = new DiscLibrary(root, args[2]);
        DiscLibrary usa = new DiscLibrary(root, args[3]), pal = new DiscLibrary(root, args[4]);
        File stage = new File(root, "game.part");
        try {
            assert both.supports(false) && both.supports(true);
            assert usa.supports(false) && !usa.supports(true);
            assert !pal.supports(false) && pal.supports(true);
            assert both.disc(false).equals(new File(root, "game.iso"));
            assert both.disc(true).equals(new File(root, "GS9P6S/game.iso"));
            for (int i = 0; i < 2; i++) {
                boolean europe = i == 1;
                Files.copy(new File(args[i]).toPath(), stage.toPath());
                reject(europe ? usa : pal, stage, europe ? "GS9P6S" : "GS9E6S");
                assert !both.disc(europe).exists();
                boolean detected = both.install(stage);
                assert detected == europe && both.available(europe) && !stage.exists();
                assert both.initialPal(europe) == europe;
            }
            Files.write(stage.toPath(), new byte[16]);
            reject(both, stage, "короткий");
            assert !usa.initialPal(true) && pal.initialPal(false);
            for (boolean europe : new boolean[]{true, false, true}) {
                assert both.initialPal(europe) == europe;
                DiscImage.verify(both.disc(europe), europe);
            }
            System.out.println("PASS APK inventory, regional imports, invalid replacement, restart and switching");
        } finally {
            Files.deleteIfExists(stage.toPath());
            for (boolean europe : new boolean[]{false, true}) Files.deleteIfExists(both.disc(europe).toPath());
            Files.deleteIfExists(both.home(true).toPath());
            Files.delete(root.toPath());
        }
    }
}
