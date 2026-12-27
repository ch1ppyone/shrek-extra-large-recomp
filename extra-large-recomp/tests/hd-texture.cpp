// Synthetic GX input for scripts/check-hd-texture.sh, no game image or GL context required.
#include "runtime.h"
#include "gx/render.h"
#include "gx/texture.h"
#include <cassert>
#include <fstream>

static uint8_t ram[1024]{};
uint8_t* g_mem = ram;
uint32_t vm_translate(uint32_t, int) { std::abort(); }

int main() {
    using namespace gx;
    TexParams p{0, TF_I4, 8, 8, 3, 0, 0};
    std::vector<std::shared_ptr<TexData>> uploads;
    texture_lookup(p, uploads);
    const auto original = uploads.back();
    assert(!original->hd_levels && original->levels.size() == 3);
    char name[64];
    snprintf(name, sizeof(name), "%016llx-0-8x8-3.rgba", (unsigned long long)original->hash);
    const std::string pixels(32 * 32 * 4, '\x56');
    for (int delta : {-1, 1, 0}) {
        std::ofstream(name, std::ios::binary).write(pixels.data(), pixels.size() + delta);
        p.addr += 128;  // Identical GX bytes at a fresh address force a cache miss.
        texture_lookup(p, uploads);
        if (delta) assert(uploads.back()->levels == original->levels);
    }
    const auto& hd = *uploads.back();
    assert(hd.width == 8 && hd.height == 8 && hd.hash == original->hash);
    assert(hd.hd_levels == 5 && hd.levels.size() == 1 && hd.levels[0].size() == 32 * 32);
    assert(!memcmp(hd.levels[0].data(), pixels.data(), pixels.size()));
    const auto id = hd.id;
    uploads.clear();
    assert(texture_lookup(p, uploads).id == id && uploads.empty());
    texture_register_efb_copy(p.addr, p.width, p.height, p.fmt);
    assert(texture_lookup(p, uploads).efb && uploads.empty());
    puts("PASS  GX dimensions, HD pixels, mip count, fallback, cache and EFB copy");
}
