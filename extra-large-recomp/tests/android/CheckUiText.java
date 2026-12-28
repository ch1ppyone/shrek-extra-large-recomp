package dev.ch1ppy.extra;

// From extra-large-recomp with JDK 17, no Android SDK needed.
// tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
// javac --release 8 -encoding UTF-8 -d "$tmp" android/src/dev/ch1ppy/extra/UiText.java tests/android/CheckUiText.java
// java -ea -cp "$tmp" dev.ch1ppy.extra.CheckUiText

public class CheckUiText {
    public static void main(String[] args) {
        for (boolean pal : new boolean[]{false, true}) {
            String[] original = UiText.gameLanguages(pal, false), installed = UiText.gameLanguages(pal, true);
            assert original.length == (pal ? 5 : 1) && installed.length == original.length + 1;
            assert installed[original.length].equals("Русский");
            assert !java.util.Arrays.asList(original).contains("Русский");
            assert UiText.gameChoice(pal, false, installed.length) == 1;
            assert UiText.gameChoice(pal, true, installed.length) == installed.length;
            assert UiText.gameChoice(pal, false, original.length) == original.length;
            String[] languages = {"en", "de", "fr", "es", "it", "en"};
            for (int i = 0; i < original.length; i++) assert original[i].equals(installed[i]);
            if (pal) for (int i = 0; i < languages.length; i++) assert UiText.palLanguage(i + 1).equals(languages[i]);
        }
        assert UiText.message("Данные диска не совпадают с GS9P6S.", true).equals("Disc data does not match GS9P6S.");
        assert UiText.message("В этом APK есть только США. Установите сборку с поддержкой Европы (GS9P6S).", true)
                .equals("This APK supports USA only. Install a build with European (GS9P6S) support.");
        assert UiText.message("В этом APK есть только Европа. Установите сборку с поддержкой США (GS9E6S).", true)
                .equals("This APK supports Europe only. Install a build with USA (GS9E6S) support.");
        String error = "Не удалось открыть диск. Повреждена таблица CISO. Прежний образ сохранён.";
        assert UiText.message(error, false).equals(error);
        assert UiText.message(error, true).equals("Could not open disc. Damaged CISO block table. The previous disc image is unchanged.");
        assert UiText.message("Карта памяти. Резервная копия повреждена.", true)
                .equals("Memory card. The backup is damaged.");
        assert UiText.message("Карта установлена · слот 2", true).equals("Card installed in slot 2");
        assert UiText.message("Перевод обновлён. Язык игры не изменён.", true).equals("Translation updated. Game language unchanged.");
        assert UiText.message("Не удалось установить перевод. Выберите исходный ZIP перевода без изменений и дополнительных файлов.", true)
                .equals("Could not install translation. Choose the original translation ZIP with no changes or extra files.");
        assert UiText.message("Не удалось установить текстуры. Нужен PNG 32 × 64 пикселей.", true)
                .equals("Could not install textures. Expected a PNG of 32 × 64 pixels.");
        String checksum = "Текстуры установлены. SHA-256 архива\n0123456789abcdef";
        assert UiText.message(checksum, true).equals("Textures installed. Archive SHA-256\n0123456789abcdef");
        assert UiText.message("GS9P6S  ·  Европа  ·  main.dol проверен", true)
                .equals("GS9P6S  ·  Europe  ·  main.dol verified");
        assert UiText.message("The game exited with an error.", false).equals("Игра завершилась с ошибкой.");
        String nativeError = "Cannot write to save folder.";
        assert UiText.message(nativeError, true).equals(nativeError);
        assert UiText.message(nativeError, false).equals("Не удалось записать данные в папку сохранений.");
        System.out.println("PASS bilingual statuses, disc, card, texture, checksum and native errors");
    }
}
