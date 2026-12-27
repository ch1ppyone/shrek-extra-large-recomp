// GS9E6S / GS9P6S regression tests against generated functions and the real boot dispatcher.
#undef NDEBUG
#include <cassert>
#include <cstdlib>
#include "runtime.h"
#include "platform.h"

static_assert(boot_exit_code(BootRequest::Stage) < 0);
static_assert(boot_exit_code(BootRequest::CardManager) == 42);
static_assert(boot_exit_code(BootRequest::Exit) == 0);
static_assert(boot_exit_code(BootRequest::Failure) == 1);

#ifdef SHREK_PAL
constexpr bool pal = true;
#else
constexpr bool pal = false;
#endif
// The common C library and SDK block moves by 0x1900. Monitor code, data and
// BSS have different layouts, so use their actual DOL addresses below.
constexpr uint32_t sdk(uint32_t us) { return pal ? us - 0x1900u : us; }
constexpr uint32_t sda = pal ? 0x804806E0 : 0x80487B00; // r13 at __start

static CPU run(uint32_t entry, uint32_t arg, BootRequest expected) {
    struct Guest { CPU cpu; uint32_t entry; } guest{{}, entry};
    guest.cpu.r[1] = 0x81700000;
    guest.cpu.r[3] = arg;
    guest.cpu.r[13] = sda;
    PlatThreadHandle thread{};
    auto invoke = [](void* data) -> void* {
        auto& g = *static_cast<Guest*>(data);
        call_indirect(&g.cpu, g.entry);
        std::abort(); // These paths must end the guest thread.
    };
    assert(plat_thread_start(thread, invoke, &guest, 8 << 20));
    assert(plat_thread_join(thread));
    assert(boot_reload_if_requested() == expected);
    assert(boot_reload_if_requested() == BootRequest::None);
    return guest.cpu;
}

int main() {
    plat_watchdog(15, 2);
    mem_init();
    timing_init();
    assert(recomp_is_function(pal ? 0x8002B1D0 : 0x8002CAD8)); // Monitor dispatch slot 14.
    assert(recomp_is_function(pal ? 0x8002BB5C : 0x8002D464));
    for (auto addr : {sdk(0x80036A8C), sdk(0x80039FA0), sdk(0x8003ACE4), sdk(0x8003ADB8), sdk(0x8003BCCC)})
        assert(recomp_is_function(addr));
    assert(!recomp_is_function(sdk(0x8003BCC8))); // Word copied into the exception vector.
    assert(!recomp_is_function(0x60));

    mem_w32(sda - 0x7BFC, pal ? 0x80395BB8 : 0x8039D058); // Empty C library exit handler list.
    for (auto status : {0u, 42u}) {
        auto c = run(sdk(0x80031278), status, status ? BootRequest::Failure : BootRequest::Exit);
        assert(c.lr == sdk(0x800312F8) && c.r[3] == status);
    }
    auto aborted = run(sdk(0x80031260), 0, BootRequest::Failure);
    assert(aborted.lr == sdk(0x80031278) && aborted.r[3] == 1);
    CPU c{};
    c.r[3] = 0x80500000;
    c.r[4] = 0x80500010;
    c.r[5] = 1;
    mem_w8(c.r[4], 1);
    call_indirect(&c, sdk(0x800312F8)); // memcmp follows exit and remains callable.
    assert(int32_t(c.r[3]) < 0);
    puts("PASS exit, abort and memcmp");

    // Throw through a synthetic handler frame and resume at the real landing pad.
    constexpr uint32_t eh = pal ? 0x803CC128 : 0x803D3548, top = 0x80500100, handler = 0x80500200;
    constexpr uint32_t callbacks = pal ? 0x80396278 : 0x8039D718;
    mem_w32(callbacks, sdk(0x80039D70));
    mem_w32(callbacks + 4, sdk(0x80039ED0));
    c.r[1] = 0x81700000;
    call_indirect(&c, sdk(0x80039E74));
    assert(c.r[3] == eh);
    mem_w32(eh + 4, top);
    mem_w32(eh + 8, 0x80500400);
    mem_w32(top, handler);
    mem_w32(handler, 0x80500300);
    mem_w32(handler + 8, 0x81710888);
    mem_w32(handler + 12, sdk(0x8003ACDC));
    mem_w32(handler + 16, 0x81720000);
    mem_w32(handler + 20, 0x81710000);
    auto caught = run(sdk(0x8003A154), 0, BootRequest::Failure);
    assert(caught.ctr == sdk(0x8003ACDC) && caught.r[31] == 0x81710880);
    assert(mem_r32(eh + 4) == 0x80500300 && mem_r32(0x81710000) == 0x81720000);
    puts("PASS exception handler and stack restoration");

    // End the monitor on its first transport callback instead of waiting for a debugger.
    constexpr uint32_t context = pal ? 0x803C3420 : 0x803CA840;
    mem_w32(context + 0x69C, sdk(0x80031260));
    mem_w32(context + 0x6A4, sdk(0x80031260));
    run(pal ? 0x8002BDA0 : 0x8002D6A8, context, BootRequest::Failure);
    assert(mem_r32(pal ? 0x80395980 : 0x8039CE20) == 1);
    puts("PASS monitor mid-entry and vector classification");
}
