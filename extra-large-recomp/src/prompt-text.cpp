#include "book-prompts.h"
#include <algorithm>
#include <array>
#include <cstring>
#include <string_view>

namespace {
using std::string_view;

// IDs in stringtable.txt. Some rows only exist in French, Italian and Spanish.
// The camera stick in 65 is independent of the remappable Z button.
struct Prompt { uint8_t id; char first, second = 0; };
constexpr Prompt prompts[] = {
    {2,'S'}, {5,'S'}, {13,'A'}, {34,'S'}, {35,'B'}, {36,'A'}, {38,'B'}, {40,'S'},
    {44,'A'}, {46,'A'}, {48,'S'}, {50,'A'}, {65,'Z'}, {66,'A'}, {70,'Y'}, {71,'B'},
    {72,'X'}, {75,'R'}, {77,'R'}, {79,'L','R'}, {81,'L','A'}, {96,'S'}, {97,'A'},
    {98,'A'}, {101,'S'}, {108,'A'}, {123,'A','X'}, {124,'Y'}
};
constexpr uint32_t base = 0x80000000u, end = 0x81800000u;
constexpr uint32_t capacity = 192, reserve = capacity * std::size(prompts);
constexpr uint32_t max_table = 65536;

struct Cached { uint32_t source, result; book::Layout layout; };
struct Strings {
    uint32_t data, tail;
    book::Layout tutorial;
    std::array<Cached, std::size(prompts)> cache;
} strings{};

const char* label(book::TextLabels labels, char key) {
    switch (key) {
    case 'S': return labels.start;
    case 'A': return labels.a;
    case 'B': return labels.b;
    case 'X': return labels.x;
    case 'Y': return labels.y;
    case 'Z': return labels.z;
    case 'L': return labels.l;
    case 'R': return labels.r;
    default: return nullptr;
    }
}

bool tutorial(uint32_t id) { return (id >= 65 && id <= 81) || id == 123 || id == 124; }

// The tutorial node stores five lines. Its word wrapper looks for the last
// space when it reaches byte 42, before testing that byte for a newline.
bool fits_tutorial(string_view line) {
    for (int row = 0; row < 5; ++row) {
        size_t cut = line.substr(0, 41).find('\n');
        if (cut == line.npos) {
            if (line.size() <= 41) return true;
            cut = line.rfind(' ', 41);
            if (cut == line.npos) return false;
        }
        line.remove_prefix(cut + 1);
    }
    return false;
}

// Only replace a complete control token. In particular English "a" can be
// an article, and the Russian guest font uses Latin A for the conjunction.
bool button_context(string_view before, string_view after, char key) {
    return after.starts_with(" BUTTON") || after.starts_with("-KNOPF") || after.starts_with("-TASTE")
        || before.ends_with("BOUTON ") || before.ends_with("PULSANTE ") || before.ends_with("BOT\xF3N ")
        || before.ends_with("PRESS ") || before.ends_with("APPUIE SUR ")
        || before.ends_with("PREMI ") || before.ends_with("PRESIONA ")
        || before.ends_with("HA\xDFM\xC8 ") || before.ends_with("HA\xDFM\xC8TE ")
        || before.ends_with("\xC7" "A\xDFM\xC8 ") || ((key == 'A' || key == 'Z') && after.starts_with(" - "));
}

bool format(char* out, string_view source, Prompt prompt, book::TextLabels labels) {
    char upper[capacity];
    std::transform(source.begin(), source.end(), upper, [](char c) {
        return char(c >= 'a' && c <= 'z' ? c - 'a' + 'A' : c);
    });
    const string_view text(upper, source.size());
    if (prompt.id == 5 && text.starts_with("PREMI A ")) prompt.first = 'A';

    size_t cursor = 0, used = 0;
    for (char key : {prompt.first, prompt.second}) {
        if (!key) break;
        const char* value = label(labels, key);
        if (!value || !*value) return false;
        const string_view replacement(value);
        if (replacement.size() > 12 || replacement.find_first_not_of("ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-/") != text.npos)
            return false;

        const size_t width = key == 'S' ? 5 : 1;
        size_t match = text.npos;
        for (size_t i = cursor; i + width <= text.size(); ++i) {
            if (i && text[i-1] != ' ' && text[i-1] != '\n' && text[i-1] != '"') continue;
            const auto token = text.substr(i, width);
            const auto after = text.substr(i + width);
            if (!after.empty() && string_view(" .,!?:-\n\"").find(after.front()) == text.npos) continue;
            if (key == 'S' ? token != "START" && token != "CTAPT" :
                token[0] != key || !button_context(text.substr(0, i), after, key)) continue;
            if (match != text.npos) return false;
            match = i;
        }
        if (match == text.npos || used + match - cursor + replacement.size() >= capacity) return false;
        std::memcpy(out + used, source.data() + cursor, match - cursor);
        used += match - cursor;
        std::memcpy(out + used, value, replacement.size());
        used += replacement.size();
        cursor = match + width;
    }
    if (used + source.size() - cursor >= capacity) return false;
    std::memcpy(out + used, source.data() + cursor, source.size() - cursor);
    used += source.size() - cursor;
    out[used] = '\0';
    return !tutorial(prompt.id) || fits_tutorial({out, used});
}
}

// Reserve one slot per prompt in the game's own string allocation. The
// original pointer array stays intact and a language reload frees both.
extern "C" uint32_t shrek_prompt_size(uint32_t bytes) {
    strings = {};
    return bytes + 1 + (bytes <= max_table ? reserve : 0);
}

extern "C" void shrek_prompt_load(uint32_t buffer, uint32_t bytes) {
    strings = {};
    if (!bytes || bytes > max_table || buffer < 0x80483000u || buffer > end - reserve - bytes - 1) return;
    strings.data = buffer;
    strings.tail = buffer + bytes + 1;
}

// The original tutorial rewraps only when its line ID changes. Keep one
// layout for all the repeated lookups between strlen and the last byte.
extern "C" int shrek_prompt_refresh() {
    const auto layout = book::layout();
    if (strings.tutorial == layout) return 0;
    strings.tutorial = layout;
    return 1;
}

extern "C" uint32_t shrek_prompt_text(uint8_t* mem, uint32_t buffer, uint32_t id, uint32_t source) {
    if (!strings.data || strings.data != buffer || source < buffer || source >= strings.tail) return source;
    const auto* row = std::find_if(std::begin(prompts), std::end(prompts), [id](Prompt p) { return p.id == id; });
    if (row == std::end(prompts)) return source;
    const auto layout = tutorial(id) ? strings.tutorial : book::layout();
    const auto slot = row - prompts;
    auto& cached = strings.cache[slot];
    if (cached.source == source && cached.layout == layout) return cached.result;
    cached = {source, source, layout};
    const auto* input = reinterpret_cast<const char*>(mem + (source - base));
    const auto* nul = static_cast<const char*>(std::memchr(input, 0, std::min(capacity, strings.tail - source)));
    char output[capacity];
    if (nul && format(output, {input, size_t(nul - input)}, *row, book::text_labels(layout))) {
        cached.result = strings.tail + slot * capacity;
        std::memcpy(mem + (cached.result - base), output, std::strlen(output) + 1);
    }
    return cached.result;
}
