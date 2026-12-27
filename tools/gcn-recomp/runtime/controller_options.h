#pragma once
#include "hw/pad.h"
#include <SDL_gamecontroller.h>
#include <algorithm>
#include <array>
#include <charconv>
#include <cstdlib>
#include <cstdio>
#include <string>
#include <string_view>

// Settings for the SDL gamepad only. controls.txt, replays and keyboards
// already emit GameCube controls and must not go through the mapping twice.
struct ControllerOptions {
    static constexpr int lt = SDL_CONTROLLER_BUTTON_MAX, rt = lt + 1;
    static constexpr std::array<uint16_t, 12> targets = {
        PAD_A, PAD_B, PAD_X, PAD_Y, PAD_START, PAD_Z, PAD_UP, PAD_DOWN, PAD_LEFT, PAD_RIGHT, PAD_L, PAD_R
    };
    std::array<int, 12> buttons = {
        SDL_CONTROLLER_BUTTON_A, SDL_CONTROLLER_BUTTON_X, SDL_CONTROLLER_BUTTON_B,
        SDL_CONTROLLER_BUTTON_Y, SDL_CONTROLLER_BUTTON_START, SDL_CONTROLLER_BUTTON_RIGHTSHOULDER,
        SDL_CONTROLLER_BUTTON_DPAD_UP, SDL_CONTROLLER_BUTTON_DPAD_DOWN,
        SDL_CONTROLLER_BUTTON_DPAD_LEFT, SDL_CONTROLLER_BUTTON_DPAD_RIGHT, lt, rt
    };
    int deadzone = 4000, c_deadzone = 1000;

    const char* button_name(uint16_t target, bool switch_positions = false) const {
        for (size_t i = 0; i < targets.size(); ++i) {
            if (targets[i] != target) continue;
            const int src = buttons[i];
            // SDL's optional positional mapping names the south button A even on Nintendo.
            if (switch_positions) {
                if (src == SDL_CONTROLLER_BUTTON_A) return "b";
                if (src == SDL_CONTROLLER_BUTTON_B) return "a";
                if (src == SDL_CONTROLLER_BUTTON_X) return "y";
                if (src == SDL_CONTROLLER_BUTTON_Y) return "x";
            }
            return src == lt ? "lefttrigger" : src == rt ? "righttrigger" :
                   SDL_GameControllerGetStringForButton(SDL_GameControllerButton(src));
        }
        return "";
    }

    bool remap(std::string_view input) {
        auto candidate = buttons;
        for (size_t i = 0; i < candidate.size(); ++i) {
            const auto comma = input.find(',');
            if ((comma == input.npos) != (i == candidate.size() - 1)) return false;
            const std::string name(input.substr(0, comma));
            int button = name == "lefttrigger" ? lt : name == "righttrigger" ? rt
                         : int(SDL_GameControllerGetButtonFromString(name.c_str()));
            if (button == SDL_CONTROLLER_BUTTON_INVALID) return false;
            candidate[i] = button;
            if (comma != input.npos) input.remove_prefix(comma + 1);
        }
        buttons = candidate;
        return true;
    }

    static int threshold(const char* setting, int fallback) {
        if (!setting) return fallback;
        const std::string_view text(setting);
        int n;
        const auto end = text.data() + text.size();
        const auto result = std::from_chars(text.data(), end, n);
        return result.ec == std::errc{} && result.ptr == end && n >= 0 && n <= 31129 ? n : fallback;
    }

    static ControllerOptions load() {
        ControllerOptions o;
        const char* mapping = std::getenv("GCN_PAD_BUTTONS");
        if (mapping && !o.remap(mapping))
            std::fprintf(stderr, "[pad] invalid GCN_PAD_BUTTONS, using standard layout\n");
        o.deadzone = threshold(std::getenv("GCN_PAD_DEADZONE"), o.deadzone);
        o.c_deadzone = threshold(std::getenv("GCN_PAD_C_DEADZONE"), o.c_deadzone);
        return o;
    }

    // Keep the original square deadzones and the other input sources' values at rest.
    template<class Button, class Axis>
    void merge(PadState& p, Button button, Axis axis) const {
        auto stick = [&](SDL_GameControllerAxis x, SDL_GameControllerAxis y, int threshold,
                         uint8_t& px, uint8_t& py) {
            const int a = axis(x), b = axis(y);
            if (std::abs(a) > threshold || std::abs(b) > threshold) {
                px = uint8_t(128 + int((a / 32767.0f) * 100.0f));
                py = uint8_t(128 - int((b / 32767.0f) * 100.0f));
            }
        };
        stick(SDL_CONTROLLER_AXIS_LEFTX, SDL_CONTROLLER_AXIS_LEFTY, deadzone, p.stick_x, p.stick_y);
        stick(SDL_CONTROLLER_AXIS_RIGHTX, SDL_CONTROLLER_AXIS_RIGHTY, c_deadzone, p.cstick_x, p.cstick_y);
        for (size_t i = 0; i < buttons.size(); ++i) {
            const int src = buttons[i];
            const int value = src == lt ? axis(SDL_CONTROLLER_AXIS_TRIGGERLEFT) :
                              src == rt ? axis(SDL_CONTROLLER_AXIS_TRIGGERRIGHT) :
                              button(SDL_GameControllerButton(src)) ? 32767 : 0;
            if (targets[i] == PAD_L || targets[i] == PAD_R) {
                auto& trigger = targets[i] == PAD_L ? p.trig_l : p.trig_r;
                if (value > 1000) trigger = std::max(trigger, uint8_t(value * 255 / 32767));
                if (value > 30000) p.buttons |= targets[i];
            } else if (value > 16383) p.buttons |= targets[i];
        }
    }
};
