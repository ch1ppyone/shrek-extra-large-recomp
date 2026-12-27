package dev.ch1ppy.extra;

import java.io.File;
import java.io.IOException;

// Run with a USA and a European ISO/CISO. Each app must reject the other disc.
public final class CheckDisc {
    public static void main(String[] args) throws IOException {
        for (int i = 0; i < 2; i++) {
            File image = new File(args[i]);
            DiscImage.verify(image, i == 1);
            try {
                DiscImage.verify(image, i != 1);
                throw new AssertionError("Wrong disc accepted by the app");
            } catch (IOException expected) {
                System.out.println("PASS matched image " + (i == 0 ? "USA" : "Europe") + " and rejected wrong region");
            }
        }
    }
}
