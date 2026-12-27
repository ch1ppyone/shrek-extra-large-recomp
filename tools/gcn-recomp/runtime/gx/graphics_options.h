#pragma once
#include <charconv>
#include <string_view>

namespace gx {
struct Aspect {
    int w = 4, h = 3;
    // Choose the closest even width for a 480-line image and equal side margins.
    constexpr int efb_width() const { return 2 * ((240 * w + h / 2) / h); }
    constexpr Aspect fit(int width, int height) const {
        return width * h <= height * w ? Aspect{width, width * h / w}
                                       : Aspect{height * w / h, height};
    }
};

struct GraphicsOptions {
    Aspect aspect;
    bool fxaa = false;
    int msaa = 0;
    bool per_pixel = false;
    int filter = 0;  // 0 is GX, 1 is linear, larger values request anisotropic sampling.
    int refresh = 0;
    bool fast_load = false;

    // 0 leaves unrelated flags to the frontend. Reject unsupported values explicitly.
    int parse(std::string_view arg) {
        if (arg == "--widescreen" || arg == "--aspect=16:9") aspect = {16, 9};
        else if (arg == "--aspect=4:3") aspect = {};
        else if (arg == "--aspect=16:10") aspect = {16, 10};
        else if (arg == "--aspect=21:9") aspect = {21, 9};
        else if (arg.starts_with("--aa=")) {
            const auto mode = arg.substr(5);
            if (mode == "off" || mode == "fxaa") msaa = 0;
            else if (mode == "msaa2" || mode == "msaa4" || mode == "msaa8") msaa = mode.back() - '0';
            else return -1;
            fxaa = mode == "fxaa";
        } else if (arg == "--lighting=pixel" || arg == "--lighting=vertex")
            per_pixel = arg == "--lighting=pixel";
        else if (arg == "--filter=native") filter = 0;
        else if (arg == "--filter=linear") filter = 1;
        else if (arg == "--filter=4x") filter = 4;
        else if (arg == "--filter=8x") filter = 8;
        else if (arg == "--filter=16x") filter = 16;
        else if (arg.starts_with("--refresh=")) {
            const auto value = arg.substr(10);
            const auto end = value.data() + value.size();
            int hz = 0;
            const auto [last, error] = std::from_chars(value.data(), end, hz);
            if (error != std::errc{} || last != end || hz < 60 || hz > 360) return -1;
            refresh = hz;
        } else if (arg == "--fast-load") fast_load = true;
        else if (arg.starts_with("--aspect=") || arg.starts_with("--filter=") ||
                 arg.starts_with("--lighting=")) return -1;
        else return 0;
        return 1;
    }
};
}
