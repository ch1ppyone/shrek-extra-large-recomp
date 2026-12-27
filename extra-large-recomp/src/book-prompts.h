#pragma once
#include <cstdint>
#include <vector>

namespace book {
enum class Device { original, keyboard, xbox, playstation, switch_pad };
void set_input(Device device, const char* confirm = "a", const char* back = "x", const char* start = "start",
               const char* x = "b", const char* y = "y", const char* z = "rightshoulder",
               const char* l = "lefttrigger", const char* r = "righttrigger");

// One snapshot for the input, guest and texture threads.
using Layout = uint64_t;
Layout layout();
struct TextLabels { const char *a, *b, *x, *y, *z, *l, *r, *start; };
TextLabels text_labels(Layout keys = layout());
struct Page;
const Page* identify(uint64_t signature);
void draw(const Page& page, Layout keys, std::vector<std::vector<uint32_t>>& levels);
}
