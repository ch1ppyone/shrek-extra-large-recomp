#include "card-ru.h"
#include "system-ru.h"
#include "language.h"
#include "mods.h"
#include <algorithm>
#include <cstdio>
#include <cstring>

extern "C" const uint8_t* shrek_keys() {
    return mods_has_file("ru", "shrek/media/english.lmp") &&
           mods_has_file("ru", "shrek/media/menus.lmp") ? shrek_ru_alphabet : nullptr;
}

extern "C" void shrek_ru_boot(uint8_t* mem) {
    if (shrek_keys()) shrek_system_ru(mem);
}

extern "C" void shrek_ru_card(uint8_t* mem) {
    if (shrek_keys()) localize_card_ru(mem);
}

extern "C" int shrek_ru_font(uint8_t* mem, uint32_t buffer, uint32_t r13) {
    return shrek_keys() && shrek_system_font_ru(mem, buffer, r13);
}

// Return zero only for the original PPC copy/format path. The map passes its
// formatted result back through the regular HUD setter (src == dst).
extern "C" int shrek_ru_hud(uint8_t* mem, uint32_t dst, uint32_t src, int32_t count, int32_t total) {
    if (!shrek_keys()) return 0;
    constexpr uint32_t base = 0x80000000u, end = 0x81800000u, original = 0x803A2DD8u;
    const uint32_t size = dst == original ? 256u : 1024u;
    if (dst != original && (dst < 0x80483000u || dst > end - size || (dst & 3))) return 1;
    auto* out = reinterpret_cast<char*>(mem + (dst - base));
    if (src < base || src >= end) {
        *out = 0;
        return 1;
    }
    const auto* in = reinterpret_cast<const char*>(mem + (src - base));
    const auto* nul = static_cast<const char*>(std::memchr(in, 0, std::min(size, end - src)));
    if (!nul) {
        *out = 0;
        return 1;
    }
    const size_t len = nul - in;
    if (src != dst) std::memmove(out, in, len + 1);
    if (total) {
        const int n = std::snprintf(out + len, size - len, " %d/%d", count, total);
        if (n < 0 || static_cast<size_t>(n) >= size - len) *out = 0;
    }
    return 1;
}
