#include "runtime.h"
#include "platform.h"
#include "gx/graphics_options.h"
#include "gx/interpolate.h"
#include "hw/dtk.h"
#include <cassert>
#include <cstdlib>
#ifdef __APPLE__
#include "gx/gl.h"
#include "gx/render_gl.h"
#include <OpenGL/OpenGL.h>
#endif

// No frontend or workers. The DI receives a synthetic 64 KiB read.
gx::Batch::~Batch() = default;
static uint8_t ram[65536];
uint8_t* g_mem = ram;
bool g_log_enabled[LOG_COUNT];
void log_msg(LogCat, const char*, ...) {}
void fatal(const char* fmt, ...) {
    va_list ap; va_start(ap, fmt); vfprintf(stderr, fmt, ap); va_end(ap);
    std::abort();
}
DtkState g_dtk;
std::mutex g_dtk_mutex;
void debug_guest_check(const char*) {}
void debug_guard_dma(const char*, uint32_t, uint32_t) {}
void pi_set_interrupt(uint32_t, bool) {}
uint32_t dma_fit(const char*, uint32_t a, uint32_t n) { assert(a + n <= sizeof ram); return n; }
PlatFile* plat_open_read(const char*) { std::abort(); }
bool plat_read_at(PlatFile*, uint64_t, void* dst, uint32_t n) { std::memset(dst, 0x5a, n); return true; }
bool mods_read_some(uint64_t, void*, uint32_t, uint32_t*) { return false; }
uint64_t mods_next_start(uint64_t) { return UINT64_MAX; }
static uint64_t delay;
void event_schedule_in(uint64_t t, EventFn fn) { delay = t; fn(); }

static uint64_t dvd(bool fast, uint32_t cmd) {
    di_set_fast_load(fast);
    di_write32(8, cmd << 24);
    di_write32(0x14, 0);
    di_write32(0x18, sizeof ram);
    di_write32(0x1c, 1);
    return delay;
}

static gx::Batch triangle(float x) {
    gx::Batch b;
    b.states.resize(1);
    auto& s = b.states[0];
    s.proj[0] = s.proj[2] = 1;
    s.proj[5] = -1;
    s.viewport[0] = s.viewport[3] = 320;
    s.viewport[1] = -240; s.viewport[4] = 240;
    s.viewport[2] = s.viewport[5] = 16777215;
    s.bp[0x21] = (639 << 12) | 479;
    s.bp[0x41] = 8; s.bp[0xf3] = 0x3f0000; s.bp[0xc0] = 0xfffc;
    b.cmds.resize(3);
    b.cmds[0].type = gx::CmdType::Draw;
    b.cmds[0].count = b.cmds[0].vcount = 3;
    b.cmds[1].type = gx::CmdType::Present;
    auto& out = b.cmds[1].copy;
    out.src_w = out.dst_w = 640;
    out.src_h = out.dst_h = 480;
    out.to_xfb = out.clear = out.clear_color = out.clear_z = true;
    out.clear_z_value = 0xffffff;
    b.cmds[2] = b.cmds[1];
    b.cmds[2].type = gx::CmdType::EfbCopy;
    b.indices = {0, 1, 2};
    b.verts.resize(3);
    b.packed.resize(3 * gx::packed_stride(0));
    for (unsigned i = 0; i < 3; ++i) {
        auto& v = b.verts[i];
        v.src_idx = i;
        v.pos[0] = x + float(int(i) - 1);
        v.pos[1] = (i == 1) ? 1 : -1;
        v.pos[2] = -10;
        std::memset(v.col, 255, sizeof v.col);
        std::memcpy(b.packed.data() + gx::packed_stride(0) * i, &v, gx::packed_stride(0));
    }
    return b;
}

static void check_motion() {
    auto a = triangle(-0.75f), b = triangle(0.75f);
    auto original = b.packed;
    gx::FrameMotion m;
    assert(m.prepare(a, b, 480));
    m.sample(0.5f);
    float x;
    std::memcpy(&x, b.packed.data() + gx::packed_stride(0), sizeof x);
    assert(x == 0 && b.verts[1].pos[0] == 0.75f);
    m.sample(1);
    assert(b.packed == original);
    assert(!m.prepare(b, b, 480));
    assert(!m.prepare(a, b, 576));
    b = triangle(800.f);
    assert(!m.prepare(a, b, 480));
    b = triangle(0.75f);
    b.states[0].proj[6] = 1;
    assert(!m.prepare(a, b, 480));
    b.states[0].proj[6] = 0;
    b.states[0].tex_id[0] = 4;
    assert(!m.prepare(a, b, 480));
    b.states[0].tex_id[0] = 0;
    b.indices = {0, 2, 1};
    assert(!m.prepare(a, b, 480));
    gx::Cmd copy{};
    copy.type = gx::CmdType::EfbCopy;
    copy.copy.writeback = true;
    b.cmds.insert(b.cmds.begin(), copy);
    assert(!m.replayable(b, 480));
    for (unsigned rate = 60; rate <= 360; ++rate) {
        gx::Cadence clock;
        unsigned count = 0;
        for (int i = 0; i < 60; ++i) count += clock.slices(rate, 1);
        assert(count == rate);
        assert(clock.slices(rate, 0) == 1 && clock.slices(rate, 6) == 1);
        count = 0;
        for (int i = 0; i < 30; ++i) count += clock.slices(rate, 2);
        assert(count == rate);
    }
}

#ifdef __APPLE__
std::atomic<uint32_t> g_vi_retrace_count{}, g_vi_xfb_addr{};
uint32_t vi_display_height() { return 480; }
std::atomic<bool> gx::g_renderer_writes_back{};
void gx::copy_writeback_done(uint32_t, std::vector<uint8_t>&&) { std::abort(); }
bool write_png(const char*, const uint8_t*, int, int) { std::abort(); }

static void check_gl(const char* ratio) {
    CGLPixelFormatAttribute attr[] = {kCGLPFAOpenGLProfile, CGLPixelFormatAttribute(kCGLOGLPVersion_GL4_Core), CGLPixelFormatAttribute(0)};
    CGLPixelFormatObj fmt;
    GLint n = 0;
    CGLContextObj ctx;
    if (CGLChoosePixelFormat(attr, &fmt, &n) || !n || CGLCreateContext(fmt, nullptr, &ctx)) {
        puts("SKIP  No offscreen OpenGL 4.1 context");
        return;
    }
    CGLDestroyPixelFormat(fmt);
    assert(CGLSetCurrentContext(ctx) == kCGLNoError);
    gx::GraphicsOptions opts;
    assert(opts.parse(ratio) == 1 && opts.parse("--aa=fxaa") == 1 && opts.parse("--filter=16x") == 1);
    const int width = opts.aspect.efb_width();
    gx::render_init(1, opts);
    GLuint fbo, tex;
    glGenFramebuffers(1, &fbo);
    glBindFramebuffer(GL_FRAMEBUFFER, fbo);
    glGenTextures(1, &tex);
    glBindTexture(GL_TEXTURE_2D, tex);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, 480, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, tex, 0);
    assert(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE);
    gx::render_set_output_fbo(fbo);
    gx::render_set_window_size(width, 480);
    auto center = [&] {
        glBindFramebuffer(GL_READ_FRAMEBUFFER, fbo);
        uint8_t row[1120 * 4];
        glReadPixels(0, 240, width, 1, GL_RGBA, GL_UNSIGNED_BYTE, row);
        int sum = 0, count = 0;
        for (int i = 0; i < width; ++i) if (row[i*4] > 128) { sum += i; ++count; }
        assert(count > 10 && count < 60);
        return sum / count;
    };
    auto a = triangle(-0.75f), b = triangle(0.75f);
    auto texture = std::make_shared<gx::TexData>();
    texture->id = 7; texture->width = texture->height = 2;
    texture->levels.emplace_back(4, 0xffffffffu);
    a.new_textures.push_back(texture);
    a.states[0].tex_id[1] = b.states[0].tex_id[1] = texture->id;
    auto filter = [] {
        GLint sampler, result;
        glActiveTexture(GL_TEXTURE1);
        glGetIntegerv(GL_SAMPLER_BINDING, &sampler);
        assert(sampler != 0);
        glGetSamplerParameteriv(sampler, GL_TEXTURE_MAG_FILTER, &result);
        glActiveTexture(GL_TEXTURE0);
        return result;
    };
    assert(gx::render_execute(a));
    assert(filter() == GL_LINEAR);
    int start = center(), mid = -1;
    assert(gx::render_motion(b, a, 2, [&](unsigned i) { assert(i == 1); mid = center(); return true; }));
    int end = center();
    assert(start < mid && mid < end && std::abs(2 * mid - start - end) <= 2);
    assert(gx::present_count() == 2 && glGetError() == GL_NO_ERROR);
    assert(std::abs(mid - width / 2) <= 1);
    assert(gx::render_motion(b, a, 3, [](unsigned i) { assert(i == 1); return false; }));
    assert(center() == end && gx::present_count() == 3);
    for (unsigned slices : {6u, 12u}) {
        unsigned shown = 0, count = gx::present_count();
        int last = start;
        assert(gx::render_motion(b, a, slices, [&](unsigned i) {
            const int pos = center();
            assert(i == ++shown && last < pos && pos < end);
            assert(std::abs(pos - (start + (end - start) * float(i) / slices)) <= 2.0f);
            last = pos;
            return true;
        }));
        assert(shown + 1 == slices && center() == end && gx::present_count() == count + 1);
        printf("PASS  %u to 360, %u intermediate draws, one game frame\n", 360/slices, shown);
    }
    b.states[0].proj[6] = 1;
    assert(gx::render_execute(b));
    assert(filter() == GL_NEAREST && glGetError() == GL_NO_ERROR);
    printf("PASS  OpenGL %s FXAA, world/HUD filtering, triangle x = %d, %d (interpolated), %d\n", ratio, start, mid, end);
    CGLSetCurrentContext(nullptr);
    CGLDestroyContext(ctx);
}
#endif

int main(int argc, char** argv) {
    assert(argc == 2);
    gx::GraphicsOptions g;
    assert(!g.refresh && !g.fxaa && !g.filter && !g.fast_load && g.aspect.efb_width() == 640);
    assert(g.parse("--widescreen") == 1 && g.aspect.efb_width() == 854);
    assert(g.parse("--aspect=16:10") == 1 && g.aspect.efb_width() == 768);
    assert(g.aspect.fit(1920,1080).w == 1728);
    assert(g.parse("--aspect=21:9") == 1 && g.aspect.efb_width() == 1120);
    assert(g.aspect.fit(1680,1080).h == 720);
    assert(g.parse("--aspect=4:3") == 1 && g.parse("--refresh=144") == 1 && g.refresh == 144);
    assert(g.parse("--aa=fxaa") == 1 && g.fxaa && g.parse("--filter=16x") == 1 && g.filter == 16);
    assert(g.parse("--fast-load") == 1 && g.fast_load);
    assert(!g.per_pixel && g.msaa == 0);
    assert(g.parse("--aa=msaa2") == 1 && g.msaa == 2 && !g.fxaa);
    assert(g.parse("--aa=msaa4") == 1 && g.msaa == 4 && !g.fxaa);
    assert(g.parse("--aa=msaa8") == 1 && g.msaa == 8 && !g.fxaa);
    assert(g.parse("--aa=off") == 1 && !g.msaa && !g.fxaa);
    assert(g.parse("--lighting=pixel") == 1 && g.per_pixel);
    assert(g.parse("--lighting=vertex") == 1 && !g.per_pixel);
    assert(g.parse("--refresh=165") == 1 && g.refresh == 165);
    assert(g.parse("--refresh=360") == 1 && g.refresh == 360);
    for (auto arg : {"--aa=none", "--aa=msaa3", "--lighting=bad", "--refresh=", "--refresh=59",
                     "--refresh=361", "--refresh=90x", "--refresh=99999999999"})
        assert(g.parse(arg) == -1);
    assert(g.refresh == 360 && g.parse("--fast") == 0);
    const auto normal = dvd(false, 0xa8);
    const auto fast = dvd(true, 0xa8);
    assert(fast < normal && fast > 0 && ram[65535] == 0x5a);
    const auto seek = dvd(false, 0xab);
    assert(dvd(true, 0xab) == seek);
    check_motion();
    puts("PASS  Graphics settings, DI, geometry, cut detection, 30/60 to all targets from 60 through 360");
#ifdef __APPLE__
    check_gl(argv[1]);
#endif
}
