// Optional asset overlays loaded from a local mod directory. See mods.cpp.
#pragma once
#include <cstdint>

// Read mods/<name>/manifest.txt (or GCN_MOD=<dir>/manifest.txt) and resolve the
// listed disc paths through the FST that boot_load placed in guest memory.
void mods_init();

// Resume disc reads for the rest of the session, including DOL reloads.
void mods_disable();

// True only if a file from the named mod directory was opened for replacement.
bool mods_has_file(const char* name, const char* path);

// Serve bytes that fall inside an overlay. Returns true if at least one byte was
// served and sets *served. A read that starts inside an overlay and crosses its
// end is served only up to the end; the caller reads the rest from the image.
bool mods_read_some(uint64_t offset, void* dst, uint32_t len, uint32_t* served);

// The next overlay start strictly after offset, or UINT64_MAX.
uint64_t mods_next_start(uint64_t offset);
