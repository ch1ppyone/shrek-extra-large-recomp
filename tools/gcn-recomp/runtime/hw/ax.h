#pragma once
#include <cstdint>

void ax_init();
void ax_process_cmdlist(uint32_t addr, uint16_t size);

#ifdef GCN_AX_VOICE
// Report running non-looping DSP ADPCM voices after mixing each 5 ms block.
// Coefficients are host-order words. A null pointer ends the list, even if empty.
void GCN_AX_VOICE(const uint16_t* coefficients, uint32_t current, uint32_t end);
#endif
