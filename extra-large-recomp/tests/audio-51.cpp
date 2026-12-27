// Use SDL's dummy driver even if this executable is run outside the test script.
#define SDL_MAIN_HANDLED
#include <SDL.h>
#include <algorithm>
#include <cassert>
#include <cstring>
#include <vector>

// Exercise the exact device fallback with a backend reporting 2, 4 or 6
// channels, or refusing the six-channel request entirely.
static int offers, attempts;
static SDL_AudioDeviceID test_open(const char* name, int capture, const SDL_AudioSpec* want,
                                   SDL_AudioSpec* have, int changes) {
    ++attempts;
    SDL_AudioSpec spec = *want;
    if (want->channels == 6) {
        assert(changes == SDL_AUDIO_ALLOW_CHANNELS_CHANGE);
        if (!offers) return 0;
        spec.channels = offers;
    } else {
        assert(want->channels == 2 && !changes);
    }
    return SDL_OpenAudioDevice(name, capture, &spec, have, changes);
}
#define SDL_OpenAudioDevice test_open
#include "audio_sdl.cpp"
#undef SDL_OpenAudioDevice

bool g_log_enabled[LOG_COUNT];
void log_msg(LogCat, const char*, ...) {}
void audio_open_wav() {}
using PCM = std::vector<int16_t>;
static const int16_t* input;
static int remaining;
void audio_render(int16_t* out, int frames) {
    if (!input) {
        std::fill_n(out, 2 * frames, 0); // dummy device thread
        return;
    }
    assert(frames <= remaining);
    std::copy_n(input, 2 * frames, out);
    input += 2 * frames;
    remaining -= frames;
}

static PCM render(const PCM& stereo, int channels, int volume = 100, int block = 512) {
    output = {};
    output.channels = channels;
    output.volume = volume;
    input = stereo.data();
    remaining = static_cast<int>(stereo.size() / 2);
    PCM result(remaining * channels);
    for (int offset = 0; remaining; ) {
        int frames = std::min(block, remaining);
        audio_callback(nullptr, reinterpret_cast<uint8_t*>(result.data() + offset), frames * channels * 2);
        offset += frames * channels;
    }
    input = nullptr;
    return result;
}

static void check_device(const char* request, int offered, int expected, int calls) {
    offers = offered;
    attempts = 0;
    SDL_setenv("GCN_AUDIO_CHANNELS", request, 1);
    if (!audio_open()) {
        std::fprintf(stderr, "SDL dummy open failed: %s\n", SDL_GetError());
        std::abort();
    }
    SDL_CloseAudioDevice(g_dev);
    assert(output.channels == expected && attempts == calls);
}

int main() {
    const PCM stereo = {12000, 12000, 12000, -12000, -32768, 32767};
    assert(render(stereo, 2) == stereo);
    assert(render(stereo, 2, 50) == PCM({6000, 6000, 6000, -6000, -16384, 16383}));
    assert(render(stereo, 6, 0) == PCM(18, 0));
    const PCM surround = render(stereo, 6);
    assert(surround[0] == surround[1] && surround[0] == 7757 && surround[2] == 6000);
    assert(!surround[4] && !surround[5]);
    assert(!surround[8] && surround[10] == 6000 && surround[11] == -6000);
    assert(surround[12] < 0 && surround[13] > 0 && surround[16] == -16383);
    assert(render(stereo, 6, 50)[2] == 3000);
    PCM dc(4096, 16000);
    const PCM low = render(dc, 6);
    assert(low == render(dc, 6, 100, 37)); // no discontinuity between callbacks
    assert(low[3] < 2 && low[low.size() - 3] >= 3998);
    for (size_t i = 0; i < dc.size(); ++i)
        if (i & 2) dc[i] = -dc[i];
    const PCM high = render(dc, 6);
    assert(std::abs(high[high.size() - 3]) <= 1);

    SDL_setenv("SDL_AUDIODRIVER", "dummy", 1);
    if (SDL_Init(SDL_INIT_AUDIO) != 0 || !SDL_GetCurrentAudioDriver() ||
        std::strcmp(SDL_GetCurrentAudioDriver(), "dummy")) return 1;
    check_device("", 6, 2, 1);
    check_device("6", 6, 6, 1);
    check_device("6", 2, 2, 1);
    check_device("6", 4, 2, 2);
    check_device("6", 0, 2, 2);
    check_device("6x", 6, 2, 1);
    SDL_Quit();
    puts("PASS  stereo, 5.1 matrix, LFE, volume, split buffers and stereo fallback on SDL dummy");
}
