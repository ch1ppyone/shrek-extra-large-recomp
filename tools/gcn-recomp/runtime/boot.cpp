// Boot: emulate what the IPL + apploader leave behind, load the DOL, start __start.
#include "runtime.h"
#include "mods.h"
#include <atomic>

static uint32_t be32(const uint8_t* p) { return ((uint32_t)p[0] << 24) | ((uint32_t)p[1] << 16) | ((uint32_t)p[2] << 8) | p[3]; }

void vi_init(); void si_init(); void exi_init(); void ai_init(); void dsp_init(); void cp_init();

static std::atomic<BootRequest> pending{BootRequest::None};

static void read_image(uint64_t offset, void* dst, uint32_t size) {
    if (!iso_read(offset, dst, size)) fatal("cannot read boot data at %llX", (unsigned long long)offset);
}

static uint8_t* boot_range(uint32_t addr, uint32_t size) {
    if (addr < 0x80000000u || size > RAM_SIZE || addr - 0x80000000u > RAM_SIZE - size)
        fatal("invalid DOL range %08X + %X", addr, size);
    return mem_ptr(addr);
}

static uint32_t load_image() {
    uint8_t hdr[0x440];
    read_image(0, hdr, sizeof(hdr));
    uint32_t dol_off = be32(hdr + 0x420), fst_off = be32(hdr + 0x424), fst_size = be32(hdr + 0x428), fst_max = be32(hdr + 0x42C);
    LOG(LOG_OS, "disc %.6s \"%s\" dol@%X fst@%X size %X", (const char*)hdr, (const char*)hdr + 0x20, dol_off, fst_off, fst_size);
    if (memcmp(hdr, GCN_DISC_ID, 6) != 0) fatal("this build was recompiled from disc %s, not %.6s", GCN_DISC_ID, (const char*)hdr);

    // ---- DOL ----
    uint8_t dh[0x100];
    read_image(dol_off, dh, sizeof(dh));
    uint32_t bss = be32(dh + 0xD8), bss_size = be32(dh + 0xDC), entry = be32(dh + 0xE0);
    // The header's BSS range spans .bss..sbss and overlaps .sdata, so zero it first.
    if (bss_size) memset(boot_range(bss, bss_size), 0, bss_size);
    for (int i = 0; i < 18; i++) {
        uint32_t off = be32(dh + 4 * i), addr = be32(dh + 0x48 + 4 * i), size = be32(dh + 0x90 + 4 * i);
        if (!size) continue;
        read_image((uint64_t)dol_off + off, boot_range(addr, size), size);
    }

    // ---- low memory (IPL boot info) ----
    memcpy(mem_ptr(0x80000000), hdr, 0x20);
    mem_w32(0x8000001C, 0xC2339F3D);
    mem_w32(0x80000020, 0x0D15EA5E);        // booted from bootrom
    mem_w32(0x80000024, 1);
    mem_w32(0x80000028, RAM_SIZE);
    mem_w32(0x8000002C, 0x10000006);        // console type: latest devkit (as Dolphin)
    mem_w32(0x800000CC, hdr[3] == 'P' ? 1 : 0);  // PAL or NTSC
    mem_w32(0x800000D0, ARAM_SIZE);
    mem_w32(0x800000F0, RAM_SIZE);
    mem_w32(0x800000F8, 162000000);         // bus clock
    mem_w32(0x800000FC, 486000000);         // cpu clock
    mem_w32(0x80000300, 0x4C000064);
    mem_w32(0x80000800, 0x4C000064);
    mem_w32(0x80000C00, 0x4C000064);

    // BI2 at the very top, FST just below it (what the apploader does).
    uint32_t bi2_addr = 0x817FE000;
    read_image(0x440, mem_ptr(bi2_addr), 0x2000);
    if (fst_size > fst_max || fst_max > bi2_addr - 0x80000000u) fatal("invalid disc FST size");
    mem_w32(0x800000F4, bi2_addr);
    uint32_t fst_addr = (bi2_addr - fst_max) & ~0x1Fu;
    read_image(fst_off, mem_ptr(fst_addr), fst_size);
    mem_w32(0x80000038, fst_addr);
    mem_w32(0x8000003C, fst_max);
    mem_w32(0x80000034, fst_addr);          // arena hi
    LOG(LOG_OS, "entry %08X, FST at %08X, BI2 at %08X", entry, fst_addr, bi2_addr);

    return entry;
}

uint32_t boot_load(const char* iso_path) {
    di_init(iso_path);
    uint32_t entry = load_image();
    vi_init();
    si_init();
    exi_init();
    ai_init();
    dsp_init();
    cp_init();
    mods_init();
    return entry;
}

void boot_request_reload(BootRequest request) {
    pending.store(request, std::memory_order_release);
}

// Only the frontend consumes requests. The disc, timers and devices stay live.
BootRequest boot_reload_if_requested() {
    const auto request = pending.exchange(BootRequest::None, std::memory_order_acquire);
    if (request == BootRequest::None) return request;
    threads_prepare_reboot();
    if (request == BootRequest::CardManager) {
        fprintf(stderr, "[card] returning to launcher for memory card management\n");
    } else if (request == BootRequest::Stage) {
        fprintf(stderr, "[stage] reloading the DOL in process\n");
        threads_start_boot(load_image());
    }
    return request;
}
