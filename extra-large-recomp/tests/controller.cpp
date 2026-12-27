#include "controller_options.h"
#include <cassert>

int main() {
    ControllerOptions defaults;
    assert(std::string_view(defaults.button_name(PAD_A)) == "a");
    assert(std::string_view(defaults.button_name(PAD_B)) == "x");
    assert(std::string_view(defaults.button_name(PAD_START)) == "start");
    assert(std::string_view(defaults.button_name(PAD_X)) == "b");
    assert(std::string_view(defaults.button_name(PAD_Y)) == "y");
    assert(std::string_view(defaults.button_name(PAD_Z)) == "rightshoulder");
    assert(std::string_view(defaults.button_name(PAD_L)) == "lefttrigger");
    assert(std::string_view(defaults.button_name(PAD_R)) == "righttrigger");
    assert(std::string_view(defaults.button_name(PAD_A, true)) == "b");
    assert(std::string_view(defaults.button_name(PAD_B, true)) == "y");
    ControllerOptions prompts;
    assert(prompts.remap("righttrigger,lefttrigger,b,y,back,rightshoulder,dpup,dpdown,dpleft,dpright,a,x"));
    assert(std::string_view(prompts.button_name(PAD_A)) == "righttrigger");
    assert(std::string_view(prompts.button_name(PAD_B)) == "lefttrigger");
    assert(std::string_view(prompts.button_name(PAD_START)) == "back");
    auto layout = defaults.buttons;
    assert(defaults.remap("a,x,b,y,start,rightshoulder,dpup,dpdown,dpleft,dpright,lefttrigger,righttrigger"));
    assert(defaults.buttons == layout);
    for (auto bad : {"", "x", "a,b,x,y,start,rightshoulder,dpup,dpdown,dpleft,dpright,a,unknown",
                     "x,b,a,y,start,rightshoulder,dpup,dpdown,dpleft,dpright,lefttrigger,righttrigger,b"})
        assert(!defaults.remap(bad) && defaults.buttons == layout);
    for (auto bad : {"31130", "-1", "5x", "", "2.5", "4000000000"})
        assert(ControllerOptions::threshold(bad, 4000) == 4000);
    const auto custom = ControllerOptions::load();
    assert(custom.deadzone == 0 && custom.c_deadzone == 31129);
    std::array<int, SDL_CONTROLLER_AXIS_MAX> axes{};
    int down = -1;
    auto apply = [&](const ControllerOptions& map, PadState pad = {}) {
        map.merge(pad, [&](auto b) { return b == down; }, [&](auto a) { return axes[a]; });
        return pad;
    };
    for (int i = 0; i < 10; ++i) {
        down = layout[i];
        assert(apply(defaults).buttons == defaults.targets[i]);
    }
    down = SDL_CONTROLLER_BUTTON_A;
    assert(apply(custom).buttons == PAD_L && apply(custom).trig_l == 255);
    down = -1;
    axes[SDL_CONTROLLER_AXIS_TRIGGERLEFT] = 16383;
    assert(!apply(custom).buttons);
    ++axes[SDL_CONTROLLER_AXIS_TRIGGERLEFT];
    assert(apply(custom).buttons == PAD_A && apply(custom).trig_l == 0);
    axes[SDL_CONTROLLER_AXIS_TRIGGERRIGHT] = 30000;
    assert(!apply(defaults).buttons && apply(defaults).trig_r == 233);
    ++axes[SDL_CONTROLLER_AXIS_TRIGGERRIGHT];
    assert(apply(defaults).buttons == PAD_R);
    PadState shared;
    shared.buttons = PAD_B;
    shared.trig_r = 255;
    shared.stick_x = 228;
    axes[SDL_CONTROLLER_AXIS_LEFTX] = 4000;
    axes[SDL_CONTROLLER_AXIS_RIGHTY] = 1000;
    auto p = apply(defaults, shared);
    assert(p.stick_x == 228 && p.cstick_y == 128 && p.trig_r == 255 && p.buttons == (PAD_B | PAD_R));
    axes[SDL_CONTROLLER_AXIS_LEFTX] = 4001;
    axes[SDL_CONTROLLER_AXIS_RIGHTY] = 1001;
    p = apply(defaults);
    assert(p.stick_x > 128 && p.cstick_y < 128);
    p = apply(custom);
    assert(p.stick_x > 128 && p.cstick_y == 128);
    axes[SDL_CONTROLLER_AXIS_RIGHTY] = -32768;
    assert(apply(custom).cstick_y == 228);
    puts("PASS  SDL layout, remapping, analog triggers, merged inputs, both deadzones and invalid settings");
}
