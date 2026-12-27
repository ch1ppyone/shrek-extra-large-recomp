// Exercise the private scheduler and its registries without booting a game.
#include "runtime/threads.cpp"
#include <cassert>
#include <cstdlib>

void fatal(const char*, ...) { std::abort(); }

static std::atomic<int> ready;

static void* parked(void* arg) {
    plat_thread_role(ThreadRole::GuestMain, "test-guest");
    ++ready;
    wait_for_baton(static_cast<HostThread*>(arg));
    std::abort();  // A retired thread must exit without receiving the baton.
}

int main() {
    plat_watchdog(30, 2);
    for (int cycle = 0; cycle < 50; ++cycle) {
        ready = 0;
        for (int k = 0; k < 4; ++k) {
            auto* h = new_host_thread();
            assert(h->id == k);
            if (!plat_thread_start(h->handle, parked, h, HOST_STACK)) std::abort();
            g_bindings[k].h = h;
        }
        while (ready != 4) std::this_thread::yield();
        assert(plat_threads().size() == 4);
        retire(g_threads.back().get());
        assert(g_threads.size() == 3 && plat_threads().size() == 3);
        assert(!g_bindings[3].h);
        threads_prepare_reboot();
        assert(!g_quit && g_threads.empty() && g_bindings.empty() && plat_threads().empty());
    }
    puts("PASS  50 thread retirement, reboot and registry cleanup cycles");
}
