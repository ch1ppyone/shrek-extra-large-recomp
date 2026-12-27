// Asset overlays for fan translations and other mods.
//
// The original disc image is never modified. A mod directory contains a
// manifest listing disc paths and files with the same base name:
//
//   mods/ru/manifest.txt
//     shrek/media/english.lmp
//     shrek/media/menus.lmp
//   mods/ru/english.lmp
//   mods/ru/menus.lmp
//
// mods_init() resolves each path through the game's own FST (already loaded in
// guest RAM by boot_load) and records the original ISO range. From then on
// iso_read() serves reads inside that range from the overlay file. The overlay
// file is padded to the original range length by the build tool, so the game's
// file size and the next file's offset stay valid.
#include "mods.h"
#include "runtime.h"
#include "platform.h"

#include <algorithm>
#include <atomic>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

struct ModFile {
    uint64_t start = 0;
    uint32_t size = 0;  // original range length; reads never go past it
    FILE* fp = nullptr;
    std::string path;
};

static std::vector<ModFile> g_mods;
static std::string g_mod_name;
// Audio can still be reading from the disc when the guest changes language.
static std::atomic<bool> g_disabled{false};

void mods_disable() { g_disabled.store(true, std::memory_order_relaxed); }

bool mods_has_file(const char* name, const char* path) {
    if (g_disabled.load(std::memory_order_relaxed) || g_mod_name != name) return false;
    for (const auto& m : g_mods)
        if (m.path == path) return true;
    return false;
}

static std::string guest_cstr(uint32_t addr, size_t max = 512) {
    std::string s;
    for (size_t i = 0; i < max; i++) {
        char c = (char)mem_r8(addr + (uint32_t)i);
        if (!c) break;
        s.push_back(c);
    }
    return s;
}

struct FstFile {
    std::string path;
    uint32_t offset = 0;
    uint32_t size = 0;
};

static void fst_walk(uint32_t fst, uint32_t name_base, uint32_t dir, const std::string& prefix,
                     std::vector<FstFile>& out) {
    uint32_t next = mem_r32(fst + dir * 12 + 8);
    for (uint32_t i = dir + 1; i < next;) {
        uint32_t type_name = mem_r32(fst + i * 12);
        std::string name = guest_cstr(name_base + (type_name & 0xFFFFFFu));
        if (type_name & 0xFF000000u) {
            fst_walk(fst, name_base, i, prefix + name + "/", out);
            i = mem_r32(fst + i * 12 + 8);
        } else {
            FstFile f;
            f.path = prefix + name;
            f.offset = mem_r32(fst + i * 12 + 4);
            f.size = mem_r32(fst + i * 12 + 8);
            out.push_back(std::move(f));
            i++;
        }
    }
}

static bool read_manifest_line(FILE* f, std::string& line) {
    char buf[1024];
    if (!fgets(buf, sizeof(buf), f)) return false;
    line = buf;
    while (!line.empty() && (line.back() == '\n' || line.back() == '\r' || line.back() == ' ' || line.back() == '\t'))
        line.pop_back();
    size_t first = line.find_first_not_of(" \t");
    if (first == std::string::npos) line.clear();
    else line = line.substr(first);
    return true;
}

void mods_init() {
    const char* env = getenv("GCN_MOD");
    std::string dir = env && *env ? env : "mods/ru";
    std::string manifest = dir + "/manifest.txt";
    FILE* mf = fopen(manifest.c_str(), "rb");
    if (!mf) {
        if (env && *env) fprintf(stderr, "[mod] %s: no manifest\n", manifest.c_str());
        return;
    }

    uint32_t fst = mem_r32(0x80000038u);
    if (!fst) {
        fprintf(stderr, "[mod] FST is not loaded; mod %s ignored\n", dir.c_str());
        fclose(mf);
        return;
    }
    std::vector<FstFile> files;
    uint32_t name_base = fst + mem_r32(fst + 8) * 12;
    fst_walk(fst, name_base, 0, "", files);

    std::string line;
    while (read_manifest_line(mf, line)) {
        if (line.empty() || line[0] == '#') continue;
        // Strip an optional leading slash.
        while (!line.empty() && line[0] == '/') line.erase(line.begin());
        const FstFile* hit = nullptr;
        for (const auto& f : files)
            if (f.path == line) { hit = &f; break; }
        if (!hit) {
            // Also accept a basename if the full path differs.
            std::string base = line.substr(line.find_last_of('/') + 1);
            for (const auto& f : files)
                if (f.path.size() >= base.size() &&
                    f.path.compare(f.path.size() - base.size(), base.size(), base) == 0) {
                    hit = &f;
                    break;
                }
        }
        if (!hit) {
            fprintf(stderr, "[mod] %s: %s not in the disc FST\n", dir.c_str(), line.c_str());
            continue;
        }
        std::string base = hit->path.substr(hit->path.find_last_of('/') + 1);
        std::string path = dir + "/" + base;
        FILE* fp = fopen(path.c_str(), "rb");
        if (!fp) {
            fprintf(stderr, "[mod] %s: missing %s\n", dir.c_str(), path.c_str());
            continue;
        }
        fseek(fp, 0, SEEK_END);
        long long fsz = ftell(fp);
        fseek(fp, 0, SEEK_SET);
        if (fsz < 0) fsz = 0;
        if ((uint64_t)fsz > hit->size) {
            fprintf(stderr,
                    "[mod] %s: %s is %lld bytes, larger than the %u-byte disc range; "
                    "pad/repack it to fit\n",
                    dir.c_str(), path.c_str(), fsz, hit->size);
            fclose(fp);
            continue;
        }
        ModFile mod;
        mod.start = hit->offset;
        mod.size = hit->size;
        mod.fp = fp;
        mod.path = hit->path;
        g_mods.push_back(std::move(mod));
        fprintf(stderr, "[mod] %s: replacing %s (%u bytes)\n", dir.c_str(),
                hit->path.c_str(), hit->size);
    }
    fclose(mf);

    dir.erase(dir.find_last_not_of("/\\") + 1);
    g_mod_name = dir.substr(dir.find_last_of("/\\") + 1);

    // Optional character-table remap for a translated font:
    //   mods/ru/font.txt
    //     table 803A27BC
    //     C0 41          # target byte <- source byte (copy the source's glyph pointer)
    //     str CF 80324C88 # target byte <- an existing texture-name string address
    //     E0 C0
    std::string font_path = dir + "/font.txt";
    FILE* ff = fopen(font_path.c_str(), "rb");
    if (ff) {
        uint32_t table = 0x803A27BCu;
        std::string fl;
        struct Remap { unsigned target, source; uint32_t ptr; bool direct; };
        std::vector<Remap> remaps;
        while (read_manifest_line(ff, fl)) {
            if (fl.empty() || fl[0] == '#') continue;
            unsigned a = 0, b = 0;
            if (sscanf(fl.c_str(), "table %x", &a) == 1) {
                table = a;
                continue;
            }
            if (sscanf(fl.c_str(), "str %x %x", &a, &b) == 2 && a < 256)
                remaps.push_back({a, 0, b, true});
            else if (sscanf(fl.c_str(), "%x %x", &a, &b) == 2 && a < 256 && b < 256)
                remaps.push_back({a, b, 0, false});
        }
        fclose(ff);
        // Uppercase/special rows first: read every source pointer before writing,
        // because a target byte may also be another row's source (e.g. C1<-C0 and
        // C0<-41). Lowercase rows then copy the already-patched uppercase rows.
        std::vector<uint32_t> ptrs(remaps.size(), 0);
        for (size_t i = 0; i < remaps.size(); i++)
            if (!(remaps[i].target >= 0xE0 || remaps[i].target == 0xB8))
                ptrs[i] = remaps[i].direct ? remaps[i].ptr
                                           : mem_r32(table + remaps[i].source * 4);
        for (size_t i = 0; i < remaps.size(); i++)
            if (!(remaps[i].target >= 0xE0 || remaps[i].target == 0xB8)) {
                if (ptrs[i]) mem_w32(table + remaps[i].target * 4, ptrs[i]);
                else fprintf(stderr, "[mod] font: source byte %02X has no glyph\n", remaps[i].source);
            }
        for (size_t i = 0; i < remaps.size(); i++)
            if (remaps[i].target >= 0xE0 || remaps[i].target == 0xB8) {
                uint32_t ptr = remaps[i].direct ? remaps[i].ptr
                                                : mem_r32(table + remaps[i].source * 4);
                if (ptr) mem_w32(table + remaps[i].target * 4, ptr);
                else fprintf(stderr, "[mod] font: lowercase source %02X has no glyph\n", remaps[i].source);
            }
        if (!remaps.empty()) fprintf(stderr, "[mod] font: %zu character remaps from %s\n",
                                     remaps.size(), font_path.c_str());
    }
}

bool mods_read_some(uint64_t offset, void* dst, uint32_t len, uint32_t* served) {
    if (g_disabled.load(std::memory_order_relaxed)) return false;
    for (auto& m : g_mods) {
        if (offset < m.start || offset >= m.start + m.size) continue;
        uint64_t rel = offset - m.start;
        uint32_t n = (uint32_t)std::min<uint64_t>(len, m.size - rel);
        fseek(m.fp, (long)rel, SEEK_SET);
        size_t got = fread(dst, 1, n, m.fp);
        if (got < n) memset((uint8_t*)dst + got, 0, n - got);
        *served = n;
        return true;
    }
    return false;
}

uint64_t mods_next_start(uint64_t offset) {
    if (g_disabled.load(std::memory_order_relaxed)) return UINT64_MAX;
    uint64_t next = UINT64_MAX;
    for (const auto& m : g_mods)
        if (m.start > offset) next = std::min(next, m.start);
    return next;
}
