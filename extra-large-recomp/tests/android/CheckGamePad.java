package dev.ch1ppy.extra;

import static android.view.KeyEvent.*;
import static dev.ch1ppy.extra.GamePad.*;

// From extra-large-recomp with JDK 17. No emulator or game data needed.
// tmp=$(mktemp -d); sdk="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platforms/android-36/android.jar"
// javac --release 8 -encoding UTF-8 -cp "$sdk" -d "$tmp" android/src/dev/ch1ppy/extra/*.java tests/android/CheckGamePad.java
// java -ea -cp "$tmp:$sdk" dev.ch1ppy.extra.CheckGamePad
public class CheckGamePad {
    public static void main(String[] args) {
        assert gamepadPrompts(0x054c, "Wireless Controller") == PLAYSTATION;
        assert gamepadPrompts(0x057e, "Pro Controller") == SWITCH;
        assert gamepadPrompts(0x045e, "Xbox Wireless Controller") == XBOX;
        assert gamepadPrompts(0, "Sony DualSense") == PLAYSTATION;
        assert gamepadPrompts(0, "DUALSHOCK 4") == PLAYSTATION;
        assert gamepadPrompts(0, "Joy-Con (L)") == SWITCH;
        assert gamepadPrompts(0, "Switch Pro Controller") == SWITCH;
        assert gamepadPrompts(0, "Generic USB gamepad") == XBOX;
        for (int detected : new int[]{GAMECUBE, PLAYSTATION, XBOX, SWITCH, KEYBOARD, GAMECUBE}) {
            assert bookPrompts(1, detected) == detected;
            assert bookPrompts(-1, detected) == detected;
            assert bookPrompts(7, detected) == detected;
            for (int choice = 2; choice <= 6; choice++) assert bookPrompts(choice, detected) == choice;
        }

        assert button(KEYCODE_X, true) == 256 && button(KEYCODE_BUTTON_A, false) == 256;
        assert button(KEYCODE_Z, true) == 512 && button(KEYCODE_BUTTON_X, false) == 512;
        assert button(KEYCODE_ENTER, true) == 4096 && button(KEYCODE_BUTTON_START, false) == 4096;
        assert button(KEYCODE_NUMPAD_ENTER, true) == 4096;
        assert button(KEYCODE_C, true) == button(KEYCODE_BUTTON_B, false);
        assert button(KEYCODE_S, true) == button(KEYCODE_BUTTON_Y, false);
        assert button(KEYCODE_Q, true) == button(KEYCODE_BUTTON_L1, false);
        assert button(KEYCODE_W, true) == button(KEYCODE_BUTTON_R2, false);
        assert button(KEYCODE_D, true) == button(KEYCODE_BUTTON_R1, false);
        assert button(KEYCODE_I, true) == button(KEYCODE_DPAD_UP, false);
        assert button(KEYCODE_DPAD_UP, true) == 8 << 16;
        assert button(KEYCODE_BACK, false) == 0;
        System.out.println("PASS button prompts, pad identification and keyboard bindings");
    }
}
