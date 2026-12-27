// SDL device output for the portable mix in audio.cpp. Desktop only; Android uses
// audio_aaudio.cpp, which is the same handful of lines against a different API.
#include "runtime.h"
#include <SDL.h>
#include <algorithm>
#include <cstdlib>
#include <cstdio>
#include <cstring>
#include <string>

void audio_render(int16_t* out, int frames);
void audio_open_wav();

static constexpr int OUT_RATE = 48000;
static SDL_AudioDeviceID g_dev;
static std::string g_device;  // empty: the system's default
static struct {
    int channels = 2;
    int volume = 100;
    float low1 = 0, low2 = 0;
} output;

// A device by the name SDL lists it under, for a headset whose runtime names its own.
void audio_set_device(const char* name) { g_device = name ? name : ""; }

static void audio_callback(void*, uint8_t* stream, int len) {
    auto* samples = reinterpret_cast<int16_t*>(stream);
    if (output.channels == 2) {
        audio_render(samples, len / 4);
        if (output.volume < 100)
            for (int i = 0; i < len / 2; ++i) samples[i] = (int16_t)(samples[i] * output.volume / 100);
        return;
    }

    // Render once into the last third. Expanding forwards cannot overwrite
    // another frame's input, and keeps the filter in chronological order.
    const int frames = len / 12;
    auto* stereo = samples + frames * 4;
    audio_render(stereo, frames);
    const float gain = output.volume / 100.0f;
    constexpr float alpha = 0.01558524f; // 1 - exp(-2*pi*120/48000), two cascaded poles
    constexpr float front = 0.64644661f; // 1 - 0.5/sqrt(2), reserves space for centre and sides
    for (int i = 0; i < frames; ++i) {
        const float left = stereo[2*i] * gain, right = stereo[2*i+1] * gain;
        const float mid = (left + right) * 0.5f, side = (left - right) * 0.5f;
        output.low1 += alpha * (mid - output.low1);
        output.low2 += alpha * (output.low1 - output.low2);
        // SDL2 order: FL, FR, FC, LFE, SL, SR.
        samples[6*i]   = (int16_t)(front * left);
        samples[6*i+1] = (int16_t)(front * right);
        samples[6*i+2] = (int16_t)(0.5f * mid);
        samples[6*i+3] = (int16_t)(0.25f * output.low2);
        samples[6*i+4] = (int16_t)(0.5f * side);
        samples[6*i+5] = (int16_t)(-0.5f * side);
    }
}

bool audio_open() {
    output = {};
    if (const char* value = getenv("GCN_VOLUME")) output.volume = std::clamp(atoi(value), 0, 100);
    const char* channels = getenv("GCN_AUDIO_CHANNELS");
    const bool surround = channels && !strcmp(channels, "6");
    audio_open_wav();
    SDL_AudioSpec want{}, have{};
    want.freq = OUT_RATE;
    want.format = AUDIO_S16SYS;
    want.samples = 512;
    want.callback = audio_callback;
    auto open_device = [&](const char* name) {
        if (surround) {
            want.channels = 6;
            // Ask for the backend's channel count instead of SDL's automatic downmix.
            SDL_AudioDeviceID dev = SDL_OpenAudioDevice(name, 0, &want, &have, SDL_AUDIO_ALLOW_CHANNELS_CHANGE);
            if (dev && (have.channels == 6 || have.channels == 2)) return dev;
            if (dev) SDL_CloseAudioDevice(dev);
        }
        want.channels = 2;
        return SDL_OpenAudioDevice(name, 0, &want, &have, 0);
    };
    g_dev = 0;
    if (const char* e = getenv("GCN_AUDIO_DEVICE"); e && *e) g_device = e;
    if (!g_device.empty()) {
        g_dev = open_device(g_device.c_str());
        if (g_dev) fprintf(stderr, "audio: %s\n", g_device.c_str());
        else fprintf(stderr, "audio: cannot open %s (%s); using the default\n", g_device.c_str(), SDL_GetError());
    }
    if (!g_dev) {
        g_dev = open_device(nullptr);
        char* name = nullptr;
        SDL_AudioSpec spec;
        if (g_dev && SDL_GetDefaultAudioInfo(&name, &spec, 0) == 0 && name) {
            LOG(LOG_AI, "audio: the default device, %s", name);
            SDL_free(name);
        }
    }
    if (!g_dev) {
        LOG(LOG_AI, "audio: cannot open device: %s", SDL_GetError());
        return false;
    }
    output.channels = have.channels;
    if (surround && have.channels != 6)
        fprintf(stderr, "audio: 5.1 unavailable, using stereo\n");
    LOG(LOG_AI, "audio: %u channels, %d Hz", (unsigned)have.channels, have.freq);
    SDL_PauseAudioDevice(g_dev, 0);
    return true;
}
