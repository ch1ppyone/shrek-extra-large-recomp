#include "card-ru.h"
#include "language.h"
#include <cstring>

// After the first comment copy at 80012148 (USA) or 8001195C (PAL).
// The manager reads CP1252 through NUL. Keep «ШРЕК РАЗМЕР XL» in CP1251
// in the rest of the same field for our launcher. The player name follows at +32.
void localize_card_ru(uint8_t* mem) {
    constexpr char original[] = "Shrek Extra Large";
    constexpr char title[32] = "SHREK RAZMER XL\0"
                               "\xD8\xD0\xC5\xCA \xD0\xC0\xC7\xCC\xC5\xD0 XL";
    uint8_t* field = mem + (shrek_pal ? 0x3C1C60 : 0x3C9080);
    if (std::memcmp(field, original, sizeof(original)) == 0)
        std::memcpy(field, title, sizeof(title));
}
