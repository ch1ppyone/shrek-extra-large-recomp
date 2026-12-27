// Standalone EXI card check. Run with scripts/check-memcard.sh in a disposable directory.
#include "runtime.h"
#include "hw/memcard.h"
#include <algorithm>
#include <cassert>
#include <csignal>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <sys/resource.h>
#include <unistd.h>

namespace fs = std::filesystem;
bool g_log_enabled[LOG_COUNT]{};
void log_msg(LogCat, const char*, ...) {}
uint64_t host_ns() { return 42; }
void fatal(const char*, ...) { throw "rejected"; }

static void reject(const std::string& path) {
    try { MemCard card(path, 4); }
    catch (const char*) { return; }
    assert(false);
}

static uint8_t command(MemCard& card, std::initializer_list<uint8_t> bytes, bool read = false) {
    card.select();
    for (auto b : bytes) card.transfer(b, false);
    uint8_t result = read ? card.transfer(0, true) : 0;
    bool irq = card.deselect();
    assert(irq == (*bytes.begin() >= 0xF1));
    return result;
}

int main() {
    if (!fs::create_directory("fixture")) return 1;
    fs::current_path("fixture");
    const std::string path = "slot/card.raw", tmp = path + ".tmp.42";
    MemCard card(path, 4);
    assert(fs::file_size(path) == 524288);
    command(card, {0xF2, 0, 0x50, 0, 127, 0x12, 0x34});
    MemCard loaded(path, 4);
    assert(command(loaded, {0x52, 0, 0x50, 0, 0}, true) == 0x34);
    assert(command(loaded, {0x52, 0, 0x50, 0, 127}, true) == 0x12);
    fs::copy_file(path, "original");
    auto unchanged = [&] {
        std::ifstream good("original", std::ios::binary), result(path, std::ios::binary);
        using Bytes = std::istreambuf_iterator<char>;
        assert(std::equal(Bytes(good), Bytes(), Bytes(result), Bytes()));
        assert(command(card, {0x52, 0, 0x50, 0, 0}, true) == 0x34);
    };

    fs::create_hard_link(path, tmp);
    command(card, {0xF1, 0, 0x50});
    assert(command(card, {0x83}, true) == 0x51 && fs::equivalent(tmp, path));
    unchanged();
    fs::remove(tmp);
    command(card, {0x89});
    struct rlimit limit;
    assert(getrlimit(RLIMIT_FSIZE, &limit) == 0);
    const auto saved = limit;
    limit.rlim_cur = 4096;
    signal(SIGXFSZ, SIG_IGN);
    assert(setrlimit(RLIMIT_FSIZE, &limit) == 0);
    command(card, {0xF2, 0, 0x50, 0, 0, 0x78});
    assert(setrlimit(RLIMIT_FSIZE, &saved) == 0);
    assert(command(card, {0x83}, true) == 0x49 && !fs::exists(tmp));
    unchanged();
    command(card, {0x89});

    fs::rename(path, "blocked");
    fs::create_directory(path);
    reject(path);
    command(card, {0xF4});
    assert(command(card, {0x83}, true) == 0x51 && !fs::exists(tmp));
    fs::remove(path);
    fs::rename("blocked", path);
    command(card, {0x89});
    command(card, {0xF2, 0, 0x50, 0, 127, 0x12});
    unchanged();
    if (geteuid() != 0) {
        fs::permissions(path, fs::perms::none);
        reject(path);
        fs::permissions(path, fs::perms::owner_all);
        unchanged();
    }
    for (auto size : {0, 524287, 524289}) {
        fs::resize_file(path, size);
        reject(path);
        assert(fs::file_size(path) == size);
    }
    puts("PASS  card creation, page wrap, reopen, create/write/replace failure, rollback and invalid input");
}
