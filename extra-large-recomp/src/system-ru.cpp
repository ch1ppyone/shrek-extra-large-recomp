#include "system-ru.h"
#include "language.h"
#include <array>
#include <cstring>
#include <string_view>

namespace {
constexpr uint8_t slot(char32_t ch) {
    if (ch == U'Ё') return shrek_ru_alphabet[6];
    if (ch >= U'А' && ch <= U'Я')
        return shrek_ru_alphabet[ch - U'А' + (ch > U'Е')];
    return static_cast<uint8_t>(ch);
}

struct Message {
    uint32_t offset;
    unsigned length;
    const char* prefix;
    std::u32string_view text;
};

constexpr auto messages = [] {
    std::array<Message, 7> entries{{
        {0x31bf88, 86, "The Disc", U"КРЫШКА ПРИВОДА ОТКРЫТА. ЗАКРОЙТЕ ЕЁ, ЧТОБЫ ПРОДОЛЖИТЬ."},
        {0x31c038, 46, "Please insert", U"ВСТАВЬТЕ ДИСК С ИГРОЙ ШРЕК\u00a0РАЗМЕР\u00a0XL."},
        {0x31c0a8, 91, "This is not", U"ВСТАВЛЕН ДРУГОЙ ДИСК. ВСТАВЬТЕ ДИСК С ИГРОЙ ШРЕК\u00a0РАЗМЕР\u00a0XL."},
        {0x31c154, 123, "An error", U"ПРОИЗОШЛА ОШИБКА. ВЫКЛЮЧИТЕ ПИТАНИЕ И СЛЕДУЙТЕ ИНСТРУКЦИЯМ В РУКОВОДСТВЕ К NINTENDO\u00a0GAMECUBE."},
        {0x31c288, 109, "The Game", U"НЕ УДАЛОСЬ ПРОЧИТАТЬ ДИСК. ПОДРОБНОСТИ СМ. В РУКОВОДСТВЕ К NINTENDO\u00a0GAMECUBE."},
        {0x329628, 12, "Select level", U"ВЫБОР УРОВНЯ"},
        {0x329638, 11, "Start level", U"НАЧАТЬ"},
    }};
    if constexpr (shrek_pal) {
        // PAL uses a single English prompt for a missing and a wrong disc.
        entries[0].offset = 0x317b6c;
        entries[1].offset = 0x317c38;
        entries[2] = entries[1];
        entries[3].offset = 0x317d28;
        entries[4].offset = 0x317fd0;
        entries[5].offset = 0x3242a8;
        entries[6].offset = 0x3242b8;
    }
    return entries;
}();

constexpr uint32_t base = 0x80000000, fst = shrek_pal ? 0x817fd560 : 0x817fdbc0;
constexpr uint32_t sda = shrek_pal ? 0x804806e0 : 0x80487b00;
constexpr uint32_t activeMessage = shrek_pal ? 0x3c1c1c : 0x3c903c;
#ifdef SHREK_PAL
constexpr uint32_t dvdRefs[] = {0x39571c, 0x395780, 0x3957bc, 0x39580c, 0x395884};
#else
constexpr uint32_t dvdRefs[] = {0x39cbc0, 0x39cc24, 0x39cc60, 0x39ccb0, 0x39cd28};
#endif
constexpr uint32_t reserve = 1536; // Five 300-byte strings, NULs and 32-byte alignment.

// One 5x7 bitmap per used slot. Latin lookalikes already have the same menu code.
struct Glyph { char32_t ch; uint8_t rows[7]; };
constexpr Glyph font[] = {
    {U'А',{14,17,17,31,17,17,17}}, {U'Б',{31,16,16,30,17,17,30}},
    {U'В',{30,17,17,30,17,17,30}}, {U'Г',{31,16,16,16,16,16,16}},
    {U'Д',{6,10,10,10,10,31,17}},  {U'Е',{31,16,16,30,16,16,31}},
    {U'Ё',{10,0,31,16,30,16,31}},  {U'Ж',{21,21,21,14,21,21,21}},
    {U'З',{14,17,1,6,1,17,14}},    {U'И',{17,17,19,21,25,17,17}},
    {U'Й',{10,4,17,19,21,25,17}},  {U'К',{17,18,20,24,20,18,17}},
    {U'Л',{7,9,9,9,9,9,17}},       {U'М',{17,27,21,21,17,17,17}},
    {U'Н',{17,17,17,31,17,17,17}}, {U'О',{14,17,17,17,17,17,14}},
    {U'П',{31,17,17,17,17,17,17}}, {U'Р',{30,17,17,30,16,16,16}},
    {U'С',{14,17,16,16,16,17,14}}, {U'Т',{31,4,4,4,4,4,4}},
    {U'У',{17,17,17,15,1,1,14}},   {U'Х',{17,17,10,4,10,17,17}},
    {U'Ц',{18,18,18,18,18,31,1}},  {U'Ч',{17,17,17,15,1,1,1}},
    {U'Ш',{21,21,21,21,21,21,31}}, {U'Щ',{21,21,21,21,21,31,1}},
    {U'Ъ',{24,8,8,14,9,9,14}},     {U'Ы',{17,17,17,29,21,21,29}},
    {U'Ь',{16,16,16,30,17,17,30}}, {U'Э',{14,17,1,7,1,17,14}},
    {U'Ю',{18,21,21,29,21,21,18}},
    {U'Я',{15,17,17,15,5,9,17}},   {U'D',{30,17,17,17,17,17,30}},
    {U'G',{14,17,16,23,17,17,15}}, {U'I',{14,4,4,4,4,4,14}},
    {U'L',{16,16,16,16,16,16,31}}, {U'N',{17,17,25,21,19,17,17}},
    {U'U',{17,17,17,17,17,17,14}}, {U'.',{0,0,0,0,0,6,6}},
    {U',',{0,0,0,0,6,6,4}},       {U'!',{4,4,4,4,4,0,4}},
    {U'?',{14,17,1,2,4,0,4}},     {U'-',{0,0,0,31,0,0,0}},
};

uint32_t get32(const uint8_t* p) {
    return uint32_t(p[0]) << 24 | p[1] << 16 | p[2] << 8 | p[3];
}

void put32(uint8_t* p, uint32_t n) {
    p[0] = n >> 24;
    p[1] = n >> 16;
    p[2] = n >> 8;
    p[3] = n;
}

bool fits_dvd(std::u32string_view text) {
    // fn_80029334 accumulates (24 * glyphWidth + 0.5) / 16 and truncates.
    // fn_8000EF00 wraps at spaces above 550 px, from y=200 in steps of 28.
    if (text.empty() || text.size() > 300) return false;
    int line = 0, word = 0, rows = 1;
    for (auto ch : text) {
        const bool space = ch == U' ' || ch == 0xa0;
        if (!space) {
            bool known = false;
            for (const auto& glyph : font)
                if (slot(glyph.ch) == slot(ch)) { known = true; break; }
            if (!known || (ch > 127 && ch != U'Ё' && (ch < U'А' || ch > U'Я'))) return false;
        }
        const int width = 48 * (space ? 6 : 12) + 1; // 1/32 pixel units
        word = ch == U' ' ? 0 : word + width;
        if (word / 32 > 550) return false;
        line += width;
        if (line / 32 > 550) {
            if (++rows > 10) return false;
            line = word;
        }
    }
    return true;
}

void install(uint8_t* mem, const std::array<Message, 7>& entries) {
    uint32_t high = fst;
    uint32_t offsets[messages.size()];
    for (size_t i = 0; i < entries.size(); ++i) {
        const auto& m = entries[i];
        const auto* start = mem + m.offset;
        if (std::memcmp(start, m.prefix, std::strlen(m.prefix)) ||
            std::memchr(start, 0, m.length + 1) != start + m.length) return;
        offsets[i] = m.offset;
        if (i < std::size(dvdRefs)) {
            if (get32(mem + dvdRefs[i]) != base + m.offset || !fits_dvd(m.text)) return;
            if (m.text.size() > m.length) {
                high -= uint32_t(m.text.size() + 1);
                offsets[i] = high - base;
            }
        } else if (m.text.size() > m.length) {
            // Select level has three verified padding bytes before Start level.
            if (i != 5 || m.text.size() > 15 || get32(start + 12)) return;
        }
    }
    // OSInit reads ArenaHi at 8003B79C. boot.cpp resets it to the FST on each boot.
    if (high != fst) {
        high &= ~31u;
        if (high < fst - reserve || get32(mem + 0x34) != fst || get32(mem + 0x38) != fst) return;
        put32(mem + 0x34, high);
    }
    for (size_t i = 0; i < entries.size(); ++i) {
        const auto& m = entries[i];
        auto* p = mem + offsets[i];
        if (offsets[i] != m.offset) put32(mem + dvdRefs[i], base + offsets[i]);
        else std::memset(p, 0, m.length);
        for (auto ch : m.text) *p++ = slot(ch);
        *p = 0;
    }
}
}

void shrek_system_ru(uint8_t* mem) {
    install(mem, messages);
}

#ifdef SHREK_SYSTEM_RU_TEST
void shrek_test_system_ru(uint8_t* mem, const std::array<std::u32string_view, 7>& texts) {
    auto sample = messages;
    for (size_t i = 0; i < sample.size(); ++i)
        if (!texts[i].empty()) sample[i].text = texts[i];
    install(mem, sample);
}
#endif

bool shrek_system_font_ru(uint8_t* mem, uint32_t guestBuffer, uint32_t r13) {
    // fn_80028EE8 allocates 0x20120 bytes. Only replace the missing IPL font
    // for a translated DVD message, never for the separate license screen.
    if (r13 != sda || guestBuffer < 0x80483000 || (guestBuffer & 31) ||
        guestBuffer > fst - reserve - 0x20120) return false;
    const uint32_t active = get32(mem + activeMessage);
    bool dvd = false;
    for (int i = 0; i < 5; ++i) {
        auto& m = messages[i];
        if (active != get32(mem + dvdRefs[i])) continue;
        if (active == base + m.offset || (active >= fst - reserve && active < fst &&
                active >= get32(mem + 0x34) && get32(mem + 0x38) == fst))
            dvd = mem[active - base] == slot(m.text.front());
    }
    if (!dvd) return false;

    // OSGetFontTexture indexes the ANSI sheet by byte - 32. Leave a blank
    // border on all sides so GX linear filtering never samples another letter.
    auto* f = mem + (guestBuffer - 0x80000000);
    constexpr uint32_t sheet = 0x120, bytes = 256 * 256 / 2;
    std::memset(f, 0, sheet + bytes);
    f[17] = f[19] = 16;                // cell width, height
    put32(f + 20, bytes);             // I4 format at +24 is zero
    f[27] = f[29] = 16;               // columns, rows
    f[30] = f[32] = 1;                // sheet width, height
    f[35] = 48;                       // width table
    put32(f + 36, sheet);
    put32(f + 40, bytes);
    f[48] = f[48 + 0xa0 - 32] = 6;    // space and nonbreaking space
    for (const auto& glyph : font) {
        int i = slot(glyph.ch) - 32;
        f[48 + i] = 12;
        auto* tile = f + sheet + (i / 16 * 64 + (i % 16) * 2) * 32;
        // I4 packs two pixels per byte and four 8x8 tiles per character.
        for (int y = 1; y <= 14; ++y) {
            auto* row = tile + (y / 8) * 32 * 32 + (y % 8) * 4;
            for (int x = 1; x <= 5; ++x)
                if (glyph.rows[(y - 1) / 2] & (32 >> x))
                    row[(x / 4) * 32 + x % 4] = 0xff;
        }
    }
    // Same four globals as OSLoadFont (8003F620) and OSInitFont (80040014).
    auto* globals = mem + (r13 - 0x80000000 - 27688);
    put32(globals, guestBuffer);
    put32(globals + 4, guestBuffer + sheet);
    put32(globals + 8, guestBuffer + 48);
    put32(globals + 12, 16 * 16);
    return true;
}
