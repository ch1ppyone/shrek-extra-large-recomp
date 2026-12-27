#pragma once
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
    int filter = 0;  // 0 is GX, 1 is linear, larger values request anisotropic sampling.
    int refresh = 0;
    bool fast_load = false;

    // 0 leaves unrelated flags to the frontend. Reject unsupported values explicitly.
    int parse(std::string_view arg) {
        if (arg == "--widescreen" || arg == "--aspect=16:9") aspect = {16, 9};
        else if (arg == "--aspect=4:3") aspect = {};
        else if (arg == "--aspect=16:10") aspect = {16, 10};
        else if (arg == "--aspect=21:9") aspect = {21, 9};
        else if (arg == "--aa=off" || arg == "--aa=fxaa") fxaa = arg == "--aa=fxaa";
        else if (arg == "--filter=native") filter = 0;
        else if (arg == "--filter=linear") filter = 1;
        else if (arg == "--filter=4x") filter = 4;
        else if (arg == "--filter=8x") filter = 8;
        else if (arg == "--filter=16x") filter = 16;
        else if (arg == "--refresh=60") refresh = 60;
        else if (arg == "--refresh=120") refresh = 120;
        else if (arg == "--refresh=144") refresh = 144;
        else if (arg == "--fast-load") fast_load = true;
        else if (arg.find("--aspect=") == 0 || arg.find("--aa=") == 0 ||
                 arg.find("--filter=") == 0 || arg.find("--refresh=") == 0) return -1;
        else return 0;
        return 1;
    }
};
}
