package dev.ch1ppy.extra;

// From extra-large-recomp with JDK 17, no Android SDK needed.
// tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
// javac --release 8 -encoding UTF-8 -d "$tmp" android/src/dev/ch1ppy/extra/UiText.java tests/android/CheckUiText.java
// java -ea -cp "$tmp" dev.ch1ppy.extra.CheckUiText

public class CheckUiText {
    public static void main(String[] args) {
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
