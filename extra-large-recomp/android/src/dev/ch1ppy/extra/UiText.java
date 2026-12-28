package dev.ch1ppy.extra;

// Keep the original result across language changes, including error details and checksums.
final class UiText {
    static String[] gameLanguages(boolean pal, boolean installed) {
        String[] choices = pal ? new String[]{"English", "Deutsch", "Français", "Español", "Italiano", "Русский"}
                               : new String[]{"English", "Русский"};
        return installed ? choices : java.util.Arrays.copyOf(choices, choices.length - 1);
    }

    // A previous Russian selection is not a valid disc language without its regional pack.
    static int gameChoice(boolean pal, boolean installed, int saved) {
        return saved >= 1 && saved <= gameLanguages(pal, installed).length ? saved : 1;
    }

    // The Russian overlay modifies the English disc files.
    static String palLanguage(int choice) {
        switch (choice) {
            case 2: return "de";
            case 3: return "fr";
            case 4: return "es";
            case 5: return "it";
            default: return "en";
        }
    }

    private static final String[][] MESSAGES = {
        {"Выберите HD-пакет для региона этого диска.", "Choose the HD pack for this disc region."},
        {"Запуск игры…", "Starting game…"},
        {"Проверка перевода…", "Verifying translation…"},
        {"Загрузка с GitHub…", "Downloading from GitHub…"},
        {"Сначала выберите ISO или CISO.", "Choose an ISO or CISO first."},
        {"Выберите актуальный Shrek-RU-patch.zip без изменений.", "Choose the current, unmodified Shrek-RU-patch.zip."},
        {"Выберите актуальный Shrek-RU-PAL-patch.zip без изменений.", "Choose the current, unmodified Shrek-RU-PAL-patch.zip."},
        {"Данные диска не совпадают с GS9E6S.", "Disc data does not match GS9E6S."},
        {"Данные диска не совпадают с GS9P6S.", "Disc data does not match GS9P6S."},
        {"Не удалось точно восстановить перевод. Проверьте версию zlib.", "Could not reproduce the translation exactly. Check your zlib version."},
        {"Размер или SHA-256 файла релиза не совпадает.", "Release file size or SHA-256 mismatch."},
        {"Проверьте доступ к репозиторию и наличие релиза.", "Check repository access and release availability."},
        {"Не удалось загрузить файл с GitHub. Проверьте соединение.", "Could not download from GitHub. Check your connection."},
        {"Перевод установлен. Выбран русский язык игры.", "Translation installed. Game language set to Russian."},
        {"Перевод обновлён. Язык игры не изменён.", "Translation updated. Game language unchanged."},
        {"Не удалось установить перевод. ", "Could not install translation. "},
        {"Не удалось включить перевод. ", "Could not load translation. "},
        {"Выберите исходный ZIP перевода без изменений и дополнительных файлов.", "Choose the original translation ZIP with no changes or extra files."},
        {"Игра закрыта.", "Game closed."},
        {"Выберите свой образ диска США (GS9E6S). Копия займёт до 1,5 ГБ.", "Choose your US disc image (GS9E6S). The local copy uses up to 1.5 GB."},
        {"Выберите свой образ диска Европы (GS9P6S). Копия займёт до 1,5 ГБ.", "Choose your European disc image (GS9P6S). The local copy uses up to 1.5 GB."},
        {"Выберите ISO или CISO версии GS9E6S или GS9P6S.", "Choose a USA (GS9E6S) or European (GS9P6S) ISO or CISO."},
        {"В APK отсутствуют библиотеки игры.", "This APK has no game libraries."},
        {"В этом APK есть только США. Установите сборку с поддержкой Европы (GS9P6S).", "This APK supports USA only. Install a build with European (GS9P6S) support."},
        {"В этом APK есть только Европа. Установите сборку с поддержкой США (GS9E6S).", "This APK supports Europe only. Install a build with USA (GS9E6S) support."},
        {"Дождитесь завершения предыдущей игры.", "Wait for the previous game session to close."},
        {"Игра завершилась неожиданно. Проверьте карту памяти и поддержку OpenGL ES 3.0.", "The game closed unexpectedly. Check the memory card and OpenGL ES 3.0 support."},
        {"Не удалось загрузить libshrek.so. ", "Could not load libshrek.so. "},
        {"Не удалось загрузить libshrek_pal.so. ", "Could not load libshrek_pal.so. "},
        {"В этом слоте ещё нет карты.", "This slot does not have a card yet."},
        {"В этом слоте ещё нет резервных копий.", "This slot does not have any backups yet."},
        {"Проверка карты…", "Checking memory card…"},
        {"Карта экспортирована · слот ", "Card exported from slot "},
        {"Карта установлена · слот ", "Card installed in slot "},
        {"Карта памяти. ", "Memory card. "},
        {"Не удалось открыть файл для записи.", "Could not open the file for writing."},
        {"Проверка и установка текстур…", "Checking and installing textures…"},
        {"Проверка диска…", "Checking disc…"},
        {"Копирование и проверка диска…", "Copying and checking disc…"},
        {"Текстуры установлены. SHA-256 архива\n", "Textures installed. Archive SHA-256\n"},
        {"GS9E6S  ·  США  ·  main.dol проверен", "GS9E6S  ·  USA  ·  main.dol verified"},
        {"GS9P6S  ·  Европа  ·  main.dol проверен", "GS9P6S  ·  Europe  ·  main.dol verified"},
        {"Не удалось установить текстуры. ", "Could not install textures. "},
        {"Не удалось открыть диск. ", "Could not open disc. "},
        {" Прежний образ сохранён.", " The previous disc image is unchanged."},
        {"Файл недоступен.", "File unavailable."},
        {"Файл слишком большой.", "File too large."},
        {"Копирование отменено.", "Copy cancelled."},
        {"Сначала выйдите из игры и завершите перенос карты.", "Close the game and finish the current card transfer first."},
        {"Нужна карта GameCube .raw размером 512 КиБ.", "Select a 512 KiB GameCube .raw memory card."},
        {"Повреждён заголовок, каталог или таблица блоков карты.", "The card header, directory or block allocation table is damaged."},
        {"Карта недоступна.", "Memory card unavailable."},
        {"Не удалось проверить запись.", "Could not verify the saved data."},
        {"Резервная копия повреждена.", "The backup is damaged."},
        {"SHA-256 копии не совпадает.", "The backup SHA-256 checksum does not match."},
        {"Образ слишком короткий.", "Disc image too short."},
        {"Неверный размер блока CISO.", "Invalid CISO block size."},
        {"Повреждена таблица CISO.", "Damaged CISO block table."},
        {"Размер CISO не совпадает с таблицей блоков.", "The CISO size does not match the block table."},
        {"Выберите ISO или CISO американской версии GS9E6S.", "Choose the US GS9E6S ISO or CISO."},
        {"Выберите ISO или CISO европейской версии GS9P6S.", "Choose the European GS9P6S ISO or CISO."},
        {"Нужен полный образ ISO на 1 459 978 240 байт.", "Choose a full 1,459,978,240-byte ISO."},
        {"Версия main.dol не совпадает с GS9E6S. Выберите исходный диск.", "The main.dol version does not match GS9E6S. Choose the original disc."},
        {"Версия main.dol не совпадает с GS9P6S. Выберите исходный диск.", "The main.dol version does not match GS9P6S. Choose the original disc."},
        {"Смещение выходит за пределы диска.", "Offset outside the disc."},
        {"Не удалось создать временную папку текстур.", "Could not create the temporary texture folder."},
        {"Не удалось восстановить прежние текстуры.", "Could not restore the previous textures."},
        {"Допустимо от 1 до 16 384 текстур.", "The pack must contain 1 to 16,384 textures."},
        {"В корне ZIP нужны только PNG с именами из GCN_TEXLOG.", "Place only PNG files named according to GCN_TEXLOG at the root of the ZIP."},
        {"Лимит PNG — 4096 × 4096 и 256 МиБ.", "PNG limit is 4096 × 4096 pixels and 256 MiB."},
        {"Лимит распаковки — 1 ГиБ.", "The extracted pack exceeds 1 GiB."},
        {"Повтор текстуры ", "Duplicate texture "},
        {"Размер PNG превышает заявленный.", "PNG exceeds its declared size."},
        {"Повреждён PNG ", "Damaged PNG "},
        {"Нужен PNG ", "Expected a PNG of "},
        {" пикселей.", " pixels."}
    };

    static String message(String source, boolean english) {
        if (english) {
            for (String[] row : MESSAGES) source = source.replace(row[0], row[1]);
            return source;
        }
        switch (source) {
            case "Unable to initialize OpenGL ES on this device.": return "Не удалось запустить OpenGL ES на устройстве.";
            case "Unable to bind the Android game surface.": return "Не удалось подключить экран игры.";
            case "This device does not support the required OpenGL ES version.": return "Устройство не поддерживает нужную версию OpenGL ES.";
            case "The graphics context was lost. Please reopen the game.": return "Сбой графики. Запустите игру снова.";
            case "The game exited with an error.": return "Игра завершилась с ошибкой.";
            case "Cannot read the selected game image.": return "Не удалось прочитать выбранный образ диска.";
            case "Missing save folder.": return "Папка сохранений не найдена.";
            case "Cannot write to save folder.": return "Не удалось записать данные в папку сохранений.";
            case "Cannot set HD texture folder.": return "Не удалось выбрать папку текстур HD.";
            default: return source;
        }
    }
}
