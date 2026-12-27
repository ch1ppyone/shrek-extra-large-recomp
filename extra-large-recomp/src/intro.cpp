#include "runtime.h"
#include "mods.h"
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <fstream>
#include <string>
#include <vector>

namespace {
// XLB1, little-endian. Only the optional language pack contains text masks.
struct Block {
    char name[64];
    uint32_t first, end;
    uint16_t w, h, x, y, capRight, capBottom;

    bool page() const { return x || y; }
    bool active(const char* film, uint32_t frame) const {
        return first <= frame && frame < end && !strcmp(name, film);
    }
};
static_assert(sizeof(Block) == 84);
struct Layer {
    Block box;
    std::vector<uint8_t> mask;
};

std::vector<Layer> load_layers() {
    const char* dir = getenv("GCN_MOD");
    std::ifstream file(std::string(dir && *dir ? dir : "mods/ru") + "/cinema.bin", std::ios::binary);
    char magic[4];
    if (!file.read(magic, 4) || memcmp(magic, "XLB1", 4)) return {};
    std::vector<Layer> layers;
    size_t bytes = 0, records = 0;
    while (file.peek() != EOF) {
        Block b{};
        if (!file.read(reinterpret_cast<char*>(&b), sizeof(b)) || !b.name[0] || b.name[63] ||
            b.first >= b.end || !b.w || !b.h || b.x + b.w > 640 || b.y + b.h > 480 ||
            (!b.page() && (b.w > 608 || b.h > 80)) || b.capRight > b.w || b.capBottom > b.h ||
            ++records > 1024) return {};
        const size_t size = b.w * b.h;
        bytes += size;
        if (bytes > 16 * 1024 * 1024) return {};
        // Legacy XLB1 packs also contain caption panels at (0,0). Never draw them.
        if (!b.page()) {
            if (file.ignore(size).gcount() != std::streamsize(size)) return {};
            continue;
        }
        layers.push_back({b, std::vector<uint8_t>(size)});
        if (!file.read(reinterpret_cast<char*>(layers.back().mask.data()), size)) return {};
    }
    return layers;
}

const std::vector<Layer>& layers() {
    static const auto data = load_layers();
    return data;
}

const char* movie_name(uint32_t& frame) {
    const uint32_t movie = mem_r32(0x80481858u);
    if (movie < 0x80000000u || movie > 0x80000000u + RAM_SIZE - 0x174 || movie % 4)
        return nullptr;
    if (mem_r32(movie) != 0x4856514Du || mem_r32(movie + 4) != 0x3420312Eu ||
        mem_r32(movie + 8) != 0x33000000u || mem_r32(movie + 0x24) != 33333)
        return nullptr;
    // +0x174 is the decoder cursor, several frames ahead of presentation.
    frame = mem_r32(movie + 0x170);
    const uint32_t size = mem_r32(movie + 0x14), count = mem_r32(movie + 0x1C);
    if (size == 0x03BADB40u && count == 4101) return "intro";
    if (size == 0x01224C58u && count == 1172) return "extro";
    return nullptr;
}

struct Rect { int x, y, w, h; };
struct Zoom { int frame; Rect left, right; };
// Measured on the GS9E6S ending. The gutter leaves the frame during the final push-in.
constexpr Zoom keys[] = {
    {852, {84, 70, 200, 134}, {368, 347, 200, 43}},
    {864, {84, 70, 200, 134}, {368, 347, 200, 43}},
    {880, {76, 68, 202, 136}, {362, 348, 202, 44}},
    {900, {47, 60, 211, 141}, {342, 354, 212, 47}},
    {920, {-1, 50, 227, 149}, {310, 362, 228, 50}},
    {940, {-63, 36, 246, 161}, {268, 374, 251, 57}},
    {960, {-145, 21, 281, 177}, {221, 394, 281, 62}},
    {980, {-229, 7, 320, 197}, {179, 422, 317, 73}},
    {990, {-267, 0, 342, 208}, {161, 440, 337, 80}},
    {1000, {-306, -6, 365, 221}, {148, 460, 360, 87}},
    {1010, {-349, -13, 393, 235}, {132, 481, 386, 98}},
    {1020, {-396, -22, 424, 251}, {115, 504, 416, 109}},
    {1040, {-506, -42, 494, 290}, {69, 569, 501, 156}},
};

Rect zoom(int frame, bool left) {
    int i = 1;
    while (frame > keys[i].frame) ++i;
    const auto& a = keys[i-1];
    const auto& b = keys[i];
    auto blend = [&](int p, int q) {
        return p + int(std::lround(double(q-p) * (frame-a.frame) / (b.frame-a.frame)));
    };
    Rect u = left ? a.left : a.right, v = left ? b.left : b.right;
    return {blend(u.x,v.x), blend(u.y,v.y), blend(u.w,v.w), blend(u.h,v.h)};
}

#include "book-fold.h"

float mask_sample(const Layer& layer, float x, float y) {
    const auto& b = layer.box;
    int i=int(x), j=int(y);
    if (i+1>=b.w || j+1>=b.h) return 0;
    float dx=x-i, dy=y-j;
    auto p = &layer.mask[j*b.w+i];
    return (1-dy)*((1-dx)*p[0]+dx*p[1])+dy*((1-dx)*p[b.w]+dx*p[b.w+1]);
}

// GS9E6S binding. Origin, width, vertical rise and height of the foil stamp.
// The last few HVQM pictures are held twice during the opening motion.
void stamp_cover(uint8_t* rgba, const Layer& layer, int frame) {
    struct Pose { int f, x, y, width, rise, height, glint; };
    static constexpr Pose poses[] = {
        {96,269,138,140,1,50,0}, {130,276,134,144,1,52,102},
        {160,291,127,150,1,54,195}, {180,306,120,158,1,57,255},
        {210,335,106,176,2,61,255}, {222,345,100,182,2,63,255},
        {228,348,97,188,-3,64,255}, {232,348,93,193,-10,66,255},
        {236,346,90,201,-20,66,255}, {238,345,87,203,-28,65,232},
        {240,343,85,205,-35,65,206}, {242,340,82,204,-43,65,159},
        {244,338,80,201,-51,65,104}, {246,336,78,196,-59,65,72},
        {247,335,77,184,-64,65,46}, {249,330,75,169,-70,64,34},
        {251,325,73,146,-78,64,26}, {252,321,72,131,-83,64,22},
        {254,312,71,100,-88,64,14}, {256,306,69,65,-92,62,7},
    };
    if (frame < poses[0].f || frame > poses[std::size(poses)-1].f) return;
    int i = 1;
    while (frame > poses[i].f) ++i;
    auto a = poses[i-1], b = poses[i];
    float t = a.f >= 236 && b.f-a.f == 2 ? (frame==b.f ? 1.f : 0.f) : float(frame-a.f)/(b.f-a.f);
    auto lerp = [t](int x,int y) { return x + (y-x)*t; };
    float left=lerp(a.x,b.x), top=lerp(a.y,b.y), width=lerp(a.width,b.width);
    float rise=lerp(a.rise,b.rise), height=lerp(a.height,b.height);
    int light=int(lerp(a.glint,b.glint));
    constexpr int foil[] = {248,212,141};
    const auto& box = layer.box;
    auto pixel = [rgba](int x,int y) { return rgba + 4*((479-y)*640+x); };
    for (int x=int(left)-9; x<left+width+16; ++x) {
        float dx=(x-left)/width;
        float y0=top+rise*dx;
        // Sample untouched leather below the title, following its perspective.
        int leather[3]{}, upper[3]{};
        int sx=int(left+width*std::clamp(dx,.06f,.94f));
        for (int j=0;j<8;++j) {
            auto p = pixel(sx,int(y0+height+22)+j);
            auto q = frame < 238 ? pixel(sx,int(y0)-21+j) : p;
            for (int c=0;c<3;++c) {
                leather[c]+=p[c];
                upper[c]+=q[c];
            }
        }
        float tilt=std::clamp((-rise-15)/45.f,0.f,1.f);
        for (int y=std::max(0,int(y0)-32); y<y0+height+18; ++y) {
            float v=(y-y0+tilt*dx*11)/(height+tilt*dx*11), u=dx-v*5/width;
            float margin=std::min({u*width,(1-u)*width,v*height+tilt*10,(1-v)*height});
            if (margin<=-10) continue;
            int w=std::min(5,int(margin+10));
            int alpha=0;
            if (u>=0 && u<1 && v>=0 && v<1) {
                alpha = int(mask_sample(layer,u*(box.w-1),v*(box.h-1))*light/255);
            }
            auto p=pixel(x,y);
            for (int c=0;c<3;++c) {
                float blend=std::clamp(v+.12f,0.f,1.f);
                int base = int((upper[c]+blend*(leather[c]-upper[c]))/8);
                int tone = (alpha*foil[c]+(255-alpha)*base)/255;
                p[c] = (tone*w+p[c]*(5-w))/5;
            }
        }
    }
}

struct Turn {
    int step;
    uint32_t first, next;
    bool torn;
};

Turn page_turn(bool ending, uint32_t frame, const uint8_t* rgba) {
    constexpr uint32_t starts[] = {536, 1259, 1715, 2439, 3004, 678};
    constexpr uint32_t ends[] = {576, 1298, 1755, 2479, 3043, 717};
    for (int i = ending ? 5 : 0; i < (ending ? 6 : 5); ++i) {
        if (frame < starts[i]-2 || frame >= ends[i]+2) continue;
        int cursor = int(frame)-int(starts[i]);
        int matched = -1;
        // The guest can replace the XFB during conversion. Never paint a single
        // fold onto a mixture of two positions. Keep the last complete frame.
        for (int band=0; band<3; ++band) {
            const auto* row = rgba + (479-probeY[band])*640*4;
            int sum = 0;
            for (int x=8; x<632; x+=4) sum += row[4*x];
            for (int k=std::max(0,cursor-2); k<=std::min(40,cursor+4); ++k) {
                if (phaseProbe[i][k][band] != sum) continue;
                if (matched >= 0 && matched != k) return {0, 0, 0, true};
                matched = k;
                break;
            }
        }
        int step = matched < 0 ? cursor : matched-1;
        if (step < -1 || step >= 40) break;
        return {step, starts[i], ends[i], false};
    }
    return {};
}

int limit_at(const short* coords, int y) {
    if (y < 50) return coords[0];
    int i = y < 100 ? 0 : y < 200 ? 1 : 2;
    int span = 50 << i;
    return coords[i] + (coords[i+1]-coords[i])*(y-span)/span;
}

// Intersect the curved sheet with one screen row, then sample the original
// text mask in page coordinates. Each strip is 25 px wide when lying flat.
void turn_ink(uint8_t* rgba, const Layer& layer, int step, bool back) {
    // Front spans phases 0–15. Back spans 15–39. Both show at the crease.
    const auto& mesh = fold[step + (back ? 1 : 0)];
    const Block& b = layer.box;
    for (int y=0; y<444; ++y) {
        int left = limit_at(edge[step], y), right = limit_at(edge[step]+4, y);
        float px=0, py=0;
        bool firstStrip = true;
        for (int j=0; j<13; ++j) {
            const short* col = mesh[j];
            bool lower = y >= col[3];
            if (lower) col += 2;
            float t = float(y-col[1])/(col[3]-col[1]);
            float x1 = col[0]+t*(col[2]-col[0]), v1 = (lower+t)*200;
            float x0=px, v0=py;
            px=x1; py=v1;
            if (!j || (back ? x0 <= x1 : x0 >= x1)) continue;
            int lo=std::max({0, left, int(std::ceil(std::min(x0,x1)))});
            int hi=std::min({640, right, int(std::ceil(std::max(x0,x1)))});
            // The silhouette falls between two sampled columns at the apex.
            // Carry the paper (never the last printed glyph) out to its measured rim.
            if (firstStrip && back && step < 20) hi = std::min(right, hi+9);
            firstStrip = false;
            for (int x=lo; x<hi; ++x) {
                float s = std::max(0.f, (x-x0)/(x1-x0));
                float u = 320+(j-1+s)*(back ? -25 : 25)-b.x;
                float v = v0+s*(v1-v0)-b.y;
                float margin = std::min({u,v,b.w-u,b.h-v});
                if (margin < -6) continue;
                int a=0;
                if (margin>=1 && (back ? x<=x0 : x>=x0)) {
                    a = int(mask_sample(layer,u,v));
                }
                constexpr int ink[] = {57,33,16}, red[] = {137,39,23};
                auto& color = u<b.capRight && v<b.capBottom ? red : ink;
                uint8_t* p=rgba+4*((479-y)*640+x);
                // Feather outside the print area. Mixing the original shadow back in
                // also restores the blurred outline of every letter on the fold.
                int w = std::clamp(int(6*(margin+6)),0,32);
                const auto* base = paper[step]+3*(j-1);
                for (int c=0;c<3;++c) {
                    int tone=int(base[c]+s*(base[3+c]-base[c]));
                    int bg=(w*tone+(32-w)*p[c])/32;
                    p[c]=(a*color[c]+(255-a)*bg)/255;
                }
            }
        }
    }
}

void write_page(uint8_t* rgba, const Layer& layer, Rect box, int light = 256, const short* clip = nullptr) {
    auto shade = [light](int c) { return 16 + (c - 16) * light / 256; };
    auto dark = [&](const uint8_t* p) {
        return p[0] < shade(151) || p[1] < shade(132) || p[2] < shade(91);
    };
    auto pixel = [&](int x, int y) { return rgba + 4 * ((479-y)*640+x); };
    const int left = std::max(0, box.x), top = std::max(0, box.y);
    const int right = std::min(640, box.x+box.w), bottom = std::min(480, box.y+box.h);
    if (left >= right || top >= bottom) return;
    // Estimate the local parchment colour from light pixels, ignoring ink.
    constexpr int grid = 16;
    int paper[31][41][4];
    for (int j = 0; j <= (bottom-top+grid-1)/grid; ++j) {
        for (int i = 0; i <= (right-left+grid-1)/grid; ++i) {
            int sum[3]{}, count = 0, ink = 0;
            int cx = left + i*grid, cy = top + j*grid;
            for (int y = std::max(top,cy-14); y < std::min(bottom,cy+14); y += 2)
                for (int x = std::max(left,cx-14); x < std::min(right,cx+14); x += 2) {
                    auto p = pixel(x,y);
                    if (dark(p)) {
                        int distance = std::max(std::abs(x-cx), std::abs(y-cy));
                        ink = std::max(ink, 18-distance);
                        continue;
                    }
                    for (int c=0; c<3; ++c) sum[c] += p[c];
                    ++count;
                }
            paper[j][i][3] = ink;
            constexpr int fallback[] = {179,161,128};
            for (int c=0; c<3; ++c)
                paper[j][i][c] = count ? sum[c]/count : shade(fallback[c]);
        }
    }
    const Block& b = layer.box;
    auto coverage = [&](int x, int y) {
        if (box.w == b.w && box.h == b.h) return int(layer.mask[y*b.w+x]);
        // The last shot zooms slowly. Bilinear sampling keeps the type steady.
        const int sx = (x*b.w*256)/box.w, sy = (y*b.h*256)/box.h;
        const int u = sx >> 8, v = sy >> 8, t = sx & 255, s = sy & 255;
        const int u1 = std::min(u+1, b.w-1), v1 = std::min(v+1, b.h-1);
        auto row = [&](int j) {
            return layer.mask[j*b.w+u]*(256-t) + layer.mask[j*b.w+u1]*t;
        };
        return (row(v)*(256-s) + row(v1)*s) >> 16;
    };
    for (int y=top; y<bottom; ++y) {
        const int j=(y-top)/grid, dy=(y-top)%grid, v=(y-box.y)*b.h/box.h;
        int limit = clip ? limit_at(clip, y) : 0;
        // The compressed film blends the two sheets for a few pixels. Clean
        // underneath that edge, then draw the moving page over the overlap.
        int start = clip && b.x > 320 ? std::max(left,limit-6) : left;
        int finish = clip && b.x < 320 ? std::min(right,limit+6) : right;
        for (int x=start; x<finish; ++x) {
            const int i=(x-left)/grid, dx=(x-left)%grid, u=(x-box.x)*b.w/box.w;
            bool hidden = clip && (b.x < 320 ? x >= limit : x < limit);
            const int alpha = hidden ? 0 : coverage(x-box.x, y-box.y);
            constexpr int ink[] = {57,33,16}, red[] = {137,39,23};
            const auto& color = u < b.capRight && v < b.capBottom ? red : ink;
            auto p = pixel(x,y);
            int edge = std::min({x-left, right-1-x, y-top, bottom-1-y, 12});
            auto sample = [&](int c) {
                int a = paper[j][i][c]*(grid-dx) + paper[j][i+1][c]*dx;
                int d = paper[j+1][i][c]*(grid-dx) + paper[j+1][i+1][c]*dx;
                return (a*(grid-dy)+d*dy)/(grid*grid);
            };
            // Feather only on blank margins. The fourth channel measures
            // proximity to ink in the untouched frame, including thin serifs.
            if (edge < 12)
                edge = dark(p) ? 12 : std::min(12, edge + sample(3));
            if (hidden) edge = std::min(edge, 2 * (7 - std::abs(x-limit)));
            for (int c=0; c<3; ++c) {
                int base = sample(c);
                base = (edge*base + (12-edge)*p[c])/12;
                p[c] = (alpha*shade(color[c]) + (255-alpha)*base)/255;
            }
        }
    }
}
#ifdef __ANDROID__
std::atomic<int64_t> last_book_ms{-1000};
int64_t now_ms() {
    using namespace std::chrono;
    return duration_cast<milliseconds>(steady_clock::now().time_since_epoch()).count();
}
#endif
} // namespace

#ifdef __ANDROID__
// A skip can switch straight to GX without another XFB callback.
bool shrek_book_active() {
    return now_ms() - last_book_ms.load(std::memory_order_relaxed) < 500;
}
#endif

bool shrek_intro(uint8_t* rgba, uint32_t width, uint32_t height) {
    if (width != 640 || height != 480) return true;
    uint32_t frame;
    const char* name = movie_name(frame);
    if (!name || !mods_has_file("ru", "shrek/media/english.lmp") || layers().empty()) return true;
#ifdef __ANDROID__
    last_book_ms.store(now_ms(), std::memory_order_relaxed);
#endif
    // The final opening spread fades to video black. The ending starts in reverse.
    int light = 256;
    if (!strcmp(name, "intro") && frame > 3750)
        light = std::max(0, 3870 - int(frame)) * 256 / 120;
    if (!strcmp(name, "extro") && frame < 177)
        light = std::max(0, int(frame) - 80) * 256 / 97;
    const bool ending = !strcmp(name, "extro");
    if (!ending && frame >= 228 && frame <= 259) {
        // At opening speed a single late frame would expose a sliver of the title.
        static constexpr int probe[] = {10081,10163,10163,10147,10146,10146,10095,
            9807,9426,9426,8789,8789,8448,8490,7930,7930,7557,7044,7044,6660,
            6665,6750,7680,7631,8829,8845,10232,12355};
        int sum=0;
        for (int x=252; x<565; x+=4) sum+=rgba[4*((479-76)*640+x)];
        for (int k=0;k<int(std::size(probe));++k)
            if (probe[k]==sum && std::abs(int(frame)-230-k)<=2) {
                frame=230+k;
                break;
            }
    }
    const auto turn = page_turn(ending, frame, rgba);
    if (turn.torn) return false;
    // The title cover reveals the first paragraph before the first narration cue.
    short cover[4] = {};
    if (!ending && frame >= 250 && frame <= 260) {
        for (int i=2; i<4; ++i) {
            int y = i == 2 ? 200 : 400;
            int x = 320;
            while (x < 627 && rgba[4*((479-y)*640+x)] < 160) ++x;
            cover[i]=short(x-3);
        }
    }
    for (const auto& layer : layers()) {
        const Block& b = layer.box;
        if (!ending && b.active("binding", frame)) stamp_cover(rgba, layer, frame);
        if (strcmp(b.name, name)) continue;
        if (turn.first) {
            bool old = b.end == turn.first;
            if (!old && b.first != turn.next) continue;
            bool left = b.x < 320;
            if (turn.step < 0) {
                if (old) write_page(rgba, layer, {b.x,b.y,b.w,b.h});
            } else if (old == left) {
                write_page(rgba, layer, {b.x,b.y,b.w,b.h}, 256, edge[turn.step]+(left ? 0 : 4));
            }
        } else if (!ending && b.first == 305 && frame >= 250 && frame < 305)
            write_page(rgba, layer, {b.x,b.y,b.w,b.h}, 256, frame <= 260 ? cover : nullptr);
        else if (b.active(name, frame))
            write_page(rgba, layer, {b.x, b.y, b.w, b.h}, light);
        else if (b.end == 852 && !strcmp(name,"extro") && frame >= 852 && frame < 1040)
            write_page(rgba, layer, zoom(frame, b.x < 320));
    }
    if (turn.first && turn.step >= 0) {
        for (const auto& layer : layers()) {
            const Block& b = layer.box;
            if (strcmp(b.name, name)) continue;
            bool back = b.x < 320;
            if (back ? turn.step >= 15 && b.first == turn.next
                     : turn.step <= 15 && b.end == turn.first)
                turn_ink(rgba, layer, turn.step, back);
        }
    }
    return true;
}
