#include "book-prompts.h"
#include <algorithm>
#include <atomic>
#include <cmath>
#include <string_view>

namespace book {
struct Rect { int x, y, right, bottom; };
struct Page { Rect confirm, close; bool back = false; };

const Page* identify(uint64_t signature) {
    // Measured on 256x256 leaves. The same footer occurs across all eight worlds.
    static constexpr Rect next{166,220,212,251};
    static constexpr Page left{{},{},true}, english{next,{62,226,115,236}},
        german{next,{71,224,119,235}}, german_no_arrow{{},german.close},
        italian{next,{74,227,131,237}}, french{next,{113,224,161,234}},
        spanish{next,{81,226,132,236}}, russian{next,{12,229,68,241}}, old_ru{next,{21,227,69,240}};
    static constexpr Page contents[] = {
        {{107,226,141,250},{}}, {{126,226,162,251},{}}, {{78,225,115,251},{}},
        {{92,224,128,249},{}}, {{95,226,131,251},{}}
    };
    static constexpr Page blank[] = {
        {{},{119,216,173,227}}, {{},{75,216,125,227}}, {{},{82,219,139,230}},
        {{},{115,215,163,225}}, {{},{97,216,146,226}}, {{},{68,210,137,223}}
    };
    switch (signature) {
    case 0x56a623bf8674d916: case 0x4102eae0eb8fac89: case 0x726b967e7187d985: return &left;
    case 0x600eed83e6a1509f: case 0x637e05dad7ccd8af: return &english;
    case 0xf8686b9f3e7337e0: case 0x7c1f1347a287782c: case 0xecfea8a27d57790b:
    case 0x78d69c37a816449b: case 0xc6a32c26461914be: return &german;
    case 0xdc75466060e1cfc8: return &german_no_arrow; // cindy.mission_4.p2
    case 0x1c0a3fecb23c4eb8: case 0x7a63fc33fcbe6e60: return &italian;
    case 0x661719dcc646e517: case 0x5af3ec4c21dc73e7: return &french;
    case 0xfbd53113c4ea3c06: case 0x4cf3478ac90f8421: case 0xdcfb785700dfa6f4:
    case 0xd0c4917c5874086e: case 0xaf8918b4158d2263: case 0x9956ffe0d0c94a35: return &spanish;
    case 0xfdd4a018a4b0efd8: case 0xff130dcdce8e1972: return &russian;
    case 0x1da190a1271623af: case 0x8147dedb08287d37: return &old_ru;
    case 0x94604c461e583583: case 0xdea37a2a0c551432: case 0xda73edbff41834fe: return &contents[0];
    case 0x105fb2fd894baecf: return &contents[1];
    case 0x40e9422c9e8c5c51: return &contents[2];
    case 0x2122a5b92da7aa31: return &contents[3];
    case 0x90633b3704af5f61: return &contents[4];
    case 0x160ecd28aef62952: return &blank[0];
    case 0x9d0902e0b83afa74: return &blank[1];
    case 0xd986fa0b96e44e41: return &blank[2];
    case 0xc4f9c545a4d39609: return &blank[3];
    case 0x29119e9471dd9490: return &blank[4];
    case 0x8281ac36f1e8e77f: case 0xbc48d7b9722cbabb: return &blank[5];
    default: return nullptr;
    }
}

namespace {
std::atomic<Layout> current{0};
enum : uint8_t { enter = 96, space, tab, erase, up, down, left, right, menu, view, lb, rb, lt, rt, ls, rs };
uint8_t key(std::string_view name) {
    if (name.size() == 1) {
        char c = name.front();
        if (c >= 'a' && c <= 'z') c -= 'a' - 'A';
        if ((c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) return uint8_t(c);
    }
    static constexpr std::string_view names[] = {
        "Return","Space","Tab","Backspace","Up","Down","Left","Right","start","back",
        "leftshoulder","rightshoulder","lefttrigger","righttrigger","leftstick","rightstick"
    };
    for (uint8_t i = 0; i < std::size(names); ++i)
        if (name == names[i]) return uint8_t(enter + i);
    if (name == "dpup") return up;
    if (name == "dpdown") return down;
    if (name == "dpleft") return left;
    if (name == "dpright") return right;
    return '?';
}

// Five columns per character. The smallest START slot is just ten texels high.
constexpr uint8_t font[][5] = {
    {126,9,9,9,126},{127,73,73,73,54},{62,65,65,65,34},{127,65,65,34,28},
    {127,73,73,73,65},{127,9,9,9,1},{62,65,73,73,122},{127,8,8,8,127},
    {65,65,127,65,65},{32,64,65,63,1},{127,8,20,34,65},{127,64,64,64,64},
    {127,2,12,2,127},{127,4,8,16,127},{62,65,65,65,62},{127,9,9,9,6},
    {62,65,81,33,94},{127,9,25,41,70},{38,73,73,73,50},{1,1,127,1,1},
    {63,64,64,64,63},{31,32,64,32,31},{127,32,24,32,127},{99,20,8,20,99},
    {3,4,120,4,3},{97,81,73,69,67},
    {62,81,73,69,62},{0,66,127,64,0},{98,81,73,73,70},{34,65,73,73,54},
    {24,20,18,127,16},{39,69,69,69,57},{62,73,73,73,50},{1,113,9,5,3},
    {54,73,73,73,54},{38,73,73,73,62},{2,1,89,9,6}
};
bool ink(std::string_view text, float x, float y) {
    int w = int(text.size()) * 6 - 1;
    int col = int((x + 1) * w / 2), row = int((y + 1) * 3.5f);
    if (col >= w || col % 6 == 5 || row >= 7) return false;
    char c = text[col / 6];
    int i = c == '?' ? 36 : c <= '9' ? 26 + c - '0' : c - 'A';
    return (font[i][col % 6] & (1 << row)) != 0;
}

const char* label(Device d, uint8_t k) {
    static constexpr const char* xbox[] = {"MENU","VIEW","LB","RB","LT","RT","LS","RS"};
    static constexpr const char* ps[] = {"OPTIONS","SHARE","L1","R1","L2","R2","L3","R3"};
    static constexpr const char* sw[] = {"PLUS","MINUS","L","R","ZL","ZR","LS","RS"};
    static constexpr const char* keys[] = {"ENTER","SPACE","TAB","BKSP","UP","DOWN","LEFT","RIGHT"};
    if (k >= menu) return (d == Device::playstation ? ps : d == Device::switch_pad ? sw : xbox)[k-menu];
    if (k >= enter) return keys[k-enter];
    if (d == Device::playstation) {
        if (k == 'A') return "CROSS";
        if (k == 'B') return "CIRCLE";
        if (k == 'X') return "SQUARE";
        if (k == 'Y') return "TRIANGLE";
    }
    static const auto single = [] {
        struct Table { char entry[96][2]{}; } t;
        for (int i=0; i<96; ++i) t.entry[i][0] = char(i);
        return t;
    }();
    return single.entry[k];
}

bool symbol(Device d, uint8_t k, float x, float y) {
    float ax = std::abs(x), ay = std::abs(y);
    if (d == Device::playstation) {
        if (k == 'A') return std::abs(ax - ay) < .32f;
        if (k == 'X') return std::max(ax, ay) > .66f;
        if (k == 'B') return x*x + y*y > .44f && x*x + y*y < 1;
        if (k == 'Y') return ax < (y + 1) * .55f && (ax > (y + 1) * .55f - .35f || y > .65f);
    }
    if (k == menu) return d == Device::switch_pad ? (ax < .2f || ay < .2f) : (ay < .2f || ay > .62f);
    if (k == view) {
        if (d == Device::switch_pad) return ay < .2f;
        float a = std::max(std::abs(x + .32f), std::abs(y + .32f));
        float b = std::max(std::abs(x - .32f), std::abs(y - .32f));
        return (b <= .68f && b > .42f) || (b > .68f && a <= .68f && a > .42f);
    }
    if (k >= up && k <= right) {
        if (k == left || k == right) std::swap(x,y);
        if (k == down || k == right) y = -y;
        return std::abs(x) < .24f || std::abs(y + .78f - std::abs(x)) < .29f;
    }
    if (k == 'X') return std::abs(ax - ay) < .29f;
    if (k == 'Z') return ay > .7f || std::abs(x+y) < .32f;
    if (k == 'Y') return y > 0 ? ax < .19f : std::abs(ax+y) < .29f;
    if (k == 'A') return std::abs(ax-.4f*y-.46f) < .16f || (ax < .62f && std::abs(y-.29f) < .16f);
    char c = char(k);
    return ink({&c,1},x,y);
}

uint32_t mix(uint32_t a, uint32_t b, unsigned weight) {
    const auto pair = [&](unsigned shift) {
        return ((((a >> shift) & 0xff00ff) * (256 - weight) +
                 ((b >> shift) & 0xff00ff) * weight) >> 8 & 0xff00ff) << shift;
    };
    return pair(0) | pair(8);
}

void button(std::vector<uint32_t>& pixels, Rect r, Device d, uint8_t k) {
    const int scale = pixels.size() == 256 * 256 ? 1 : 4;
    const bool word = (k >= enter && k < up) || k >= lb || (d == Device::playstation && k >= menu);
    const std::string_view text = word ? label(d,k) : "";
    const bool keyboard = d == Device::keyboard;
    const bool face = k == 'A' || k == 'B' || k == 'X' || k == 'Y';
    const bool round = !keyboard && text.empty() && k != menu && k != view;
    const float h = float(r.bottom - r.y);
    // Each leaf is stretched vertically in the book mesh.
    const float w = std::min(float(r.right-r.x), text.empty() ? h * 1.58f : std::max(h * 1.58f, 6.f * text.size() + 14));
    const float radius = round ? h/2 : h*.23f;
    const float th = std::min(h - 3, h * (text.empty() ? .59f : .63f));
    const float tw = text.empty() ? th * (keyboard || (d != Device::playstation && face) ? 1.12f : 1.46f) :
                     std::min(w - 8, th * .91f * (text.size() * 6 - 1) / 5);
    uint32_t fg = keyboard ? 0xff211608 : 0xffffffff;
    if (face && d == Device::playstation)
        fg = k == 'A' ? 0xffffb578 : k == 'X' ? 0xffea92ff : k == 'B' ? 0xff6b67ff : 0xffb6ff44;
    if (face && d == Device::xbox)
        fg = k == 'A' ? 0xff4cf974 : k == 'X' ? 0xffffbd53 : k == 'B' ? 0xff6663ff : 0xff42dfff;
    for (int j = r.y*scale; j < r.bottom*scale; ++j) {
        auto row = pixels.data() + j*256*scale;
        for (int i = r.x*scale; i < r.right*scale; ++i) {
            uint32_t paper = pixels[(r.y*scale-1)*256*scale+i];
            if ((paper & 255) < 205) paper = 0xffc2ebfd;
            if ((row[i] & 255) >= 222 && ((row[i] >> 8) & 255) >= 195) paper = row[i];
            const int samples = scale == 1 ? 4 : 1;
            unsigned sum[3]{};
            for (int dy=0; dy<samples; ++dy) for (int dx=0; dx<samples; ++dx) {
                float x = (i*samples+dx+.5f)/4 - (r.right+r.x)*.5f;
                float y = (j*samples+dy+.5f)/4 - (r.bottom+r.y)*.5f;
                float u = std::max(0.f,(std::abs(x)-w/2)*h/w + radius);
                float v = std::max(0.f,std::abs(y)-h/2 + radius);
                float edge = radius-std::sqrt(u*u+v*v);
                uint32_t c = paper;
                if (edge >= 0) {
                    c = 0xff201a16;
                    if (edge > h*.065f) {
                        if (keyboard) c = y > h*.32f ? 0xffa3bdcf : 0xffe6f8ff;
                        else c = mix(0xff524940,0xff12100e,unsigned(256*(y/h+.5f)));
                    }
                    if (std::abs(x)*2 < tw && std::abs(y)*2 < th &&
                        (text.empty() ? symbol(d,k,2*x/tw,2*y/th) : ink(text,2*x/tw,2*y/th))) c = fg;
                }
                for (int n=0;n<3;++n) sum[n] += (c >> (8*n)) & 255;
            }
            row[i] = 0xff000000 | sum[0]/(samples*samples) | sum[1]/(samples*samples)<<8 | sum[2]/(samples*samples)<<16;
        }
    }
}

void paint(std::vector<std::vector<uint32_t>>& levels, Rect r, Device d, uint8_t k) {
    button(levels.front(),r,d,k);
    // Only the changed rectangle is filtered into the game's existing mip chain.
    int w = 256;
    for (size_t i=1; i<levels.size(); ++i, w/=2) {
        r = {r.x/2,r.y/2,(r.right+1)/2,(r.bottom+1)/2};
        for (int y=r.y; y<r.bottom; ++y) for (int x=r.x; x<r.right; ++x) {
            auto p = levels[i-1].data() + 2*(x+y*w);
            levels[i][x + y*(w/2)] = mix(mix(p[0],p[1],128),mix(p[w],p[w+1],128),128);
        }
    }
}
} // namespace

void set_input(Device device, const char* confirm, const char* back, const char* start,
               const char* x, const char* y, const char* z, const char* l, const char* r) {
    // Eight 7-bit key codes and one device byte, published in a single store.
    Layout keys = Layout(device);
    for (const char* s : {r,l,z,y,x,start,back,confirm}) keys = (keys << 7) | key(s ? s : "");
    current.store(device == Device::original ? 0 : keys, std::memory_order_relaxed);
}

Layout layout() { return current.load(std::memory_order_relaxed); }

static uint8_t code(Layout keys, int index) { return (keys >> (7*index)) & 127; }

TextLabels text_labels(Layout keys) {
    if (!keys) return {};
    auto name = [keys](int i) { return label(Device(keys >> 56), code(keys,i)); };
    return {name(0),name(1),name(3),name(4),name(5),name(6),name(7),name(2)};
}

void draw(const Page& page, Layout keys, std::vector<std::vector<uint32_t>>& levels) {
    auto device = Device(keys >> 56);
    if (page.back) paint(levels,{50,223,80,245},device,code(keys,1));
    if (page.confirm.right) paint(levels,page.confirm,device,code(keys,0));
    if (page.close.right) paint(levels,page.close,device,code(keys,2));
}
}
