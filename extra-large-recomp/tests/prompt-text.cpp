#include "book-prompts.h"
#include <cassert>
#include <cstring>
#include <string_view>
#include <vector>

extern "C" uint32_t shrek_prompt_size(uint32_t);
extern "C" void shrek_prompt_load(uint32_t, uint32_t);
extern "C" uint32_t shrek_prompt_text(uint8_t*, uint32_t, uint32_t, uint32_t);
extern "C" int shrek_prompt_refresh();

using book::Device;
using namespace std::literals;

int main() {
    // The string table lives in MEM1. Leave a guard byte on each side.
    constexpr uint32_t off = 0x500000, ptr = 0x80000000 + off, size = 1024;
    const auto allocated = shrek_prompt_size(size);
    assert(allocated > size + 1);
    std::vector<uint8_t> mem(off + allocated + 1, 0x5a);
    auto* data = reinterpret_cast<char*>(mem.data() + off);
    auto lookup = [&](uint32_t id, uint32_t index = 0u) {
        return shrek_prompt_text(mem.data(), ptr, id, ptr + index);
    };
    auto result = [&](uint32_t id, uint32_t index = 0u) {
        auto address = lookup(id, index);
        assert(address >= ptr && address < ptr + allocated);
        return std::string_view(data + (address - ptr));
    };
    auto load = [&](const char* text) {
        shrek_prompt_load(ptr, size);
        std::strcpy(data, text);
        shrek_prompt_refresh();
    };

    book::set_input(Device::original);
    load("press start");
    assert(lookup(2) == ptr);
    book::set_input(Device::playstation);
    assert(result(2) == "press OPTIONS");
    book::set_input(Device::switch_pad);
    assert(result(2) == "press PLUS");
    book::set_input(Device::keyboard, "X", "Z", "Return", "C", "S", "D", "Q", "W");
    assert(result(2) == "press ENTER");
    assert(lookup(54) == ptr);
    assert(data == "press start"sv);
    load("premi a per");
    assert(result(5) == "premi X per");
    load("CTAPT -");
    assert(result(5) == "ENTER -");
    load("a slot A");
    assert(lookup(126) == ptr && lookup(98) == ptr);
    load("press b button");
    assert(result(38) == "press Z button");
    load("%d\npress a");
    assert(result(108) == "%d\npress X");

    // Holding a pointer to a previous row must not alias later lookups.
    std::strcpy(data + 100, "start");
    assert(result(2, 100) == "ENTER");
    assert(result(108) == "%d\npress X");

    book::set_input(Device::playstation);
    load("the a button, a jump, x button");
    assert(result(123) == "the CROSS button, a jump, CIRCLE button");
    book::set_input(Device::xbox);
    assert(result(123) == "the CROSS button, a jump, CIRCLE button");
    assert(shrek_prompt_refresh() && !shrek_prompt_refresh());
    assert(result(123) == "the A button, a jump, B button");
    load("C-Stick Z-Knopf");
    assert(result(65) == "C-Stick RB-Knopf");
    load("L-Taste R-Taste");
    assert(result(79) == "LT-Taste RT-Taste");
    load("bouton B");
    assert(result(71) == "bouton X");
    load("bot\xf3n A");
    assert(result(66) == "bot\xf3n A");
    book::set_input(Device::xbox, "rightshoulder", "lefttrigger", "back");
    assert(shrek_prompt_refresh());
    assert(result(66) == "bot\xf3n RB");
    load("HA\xDFM\xC8 A, A B\n\xC7" "A\xDFM\xC8 X");
    assert(result(123) == "HA\xDFM\xC8 RB, A B\n\xC7" "A\xDFM\xC8 B");

    // Malformed or unexpected prompts, oversized words and invalid guest
    // addresses all fall back without touching the original text.
    load("startled");
    assert(lookup(2) == ptr);
    load("A button and A button");
    assert(lookup(66) == ptr);
    load("L button");
    assert(lookup(79) == ptr);
    load("A button\n1\n2\n3\n4\n5");
    assert(lookup(66) == ptr);
    load("A button 123456789012345678901234567890123456789012");
    assert(lookup(66) == ptr);
    load("start");
    std::memset(data + 512, 'x', 192);
    assert(lookup(2, 512) == ptr + 512);
    assert(lookup(2, size+1) == ptr + size+1);
    assert(shrek_prompt_text(mem.data(), ptr, 2, ptr - 1) == ptr - 1);
    assert(shrek_prompt_text(mem.data(), ptr + 1, 2, ptr) == ptr);
    shrek_prompt_load(0x817fffff, 64);
    assert(lookup(2) == ptr);
    assert(shrek_prompt_size(70000) == 70001);
    shrek_prompt_load(ptr, 70000);
    assert(lookup(2) == ptr);
    assert(mem[off-1] == 0x5a && mem.back() == 0x5a);
}
