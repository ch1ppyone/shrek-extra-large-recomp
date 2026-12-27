// Offscreen GX draw through the real XF, VAOs, uniform cache and TEV.
#include "gx/gl.h"
#include <OpenGL/OpenGL.h>
#include "gx/render_gl.h"
#include "gx/shadergen.h"
#include "gx/xf.cpp"
#include <bit>
#include <cassert>

namespace gx {
State g_state{};
uint32_t g_frame_counter;
TexLookup texture_lookup(const TexParams&, std::vector<std::shared_ptr<TexData>>&) { abort(); }
}
uint8_t* g_mem;
uint32_t vm_translate(uint32_t, int) { abort(); }
std::atomic<uint32_t> g_vi_xfb_addr, g_vi_retrace_count;
bool g_log_enabled[LOG_COUNT];
void log_msg(LogCat, const char*, ...) {}
uint32_t vi_display_height() { return 480; }
bool write_png(const char*, const uint8_t*, int, int) { abort(); }
[[noreturn]] void fatal(const char* fmt, ...) {
    va_list ap;
    va_start(ap, fmt);
    vfprintf(stderr, fmt, ap);
    va_end(ap);
    abort();
}

using namespace gx;
static uint32_t bits(float x) { return std::bit_cast<uint32_t>(x); }

static void setup() {
    auto& bp = g_state.bp;
    // Keep the full perspective and shade only a 16x16 square around the probe.
    bp[0x20] = (312 << 12) | 256;
    bp[0x21] = (327 << 12) | 271;
    bp[0x41] = 0x18;
    bp[0x43] = 1;
    bp[0xc0] = 0x8fffa;  // pass through the lit raster colour and alpha
    bp[0xc1] = 0x8ffd0;
    bp[0xf3] = 0x3f0000;
    bp[0xf6] = 4;
    bp[0xf7] = 14;
    g_state.cp[0x50] = (1 << 9) | (1 << 11);
    g_state.cp[0x70] = 1 | (4 << 1) | (4 << 10) | (5 << 14);
    auto& regs = g_state.xf_regs;
    regs[9] = 1;
    regs[12] = 0xff8040c8;
    regs[14] = 2 | (1 << 2) | (2 << 7); // light 0, clamped diffuse
    regs[0x1a] = regs[0x1d] = bits(320);
    regs[0x1b] = bits(-264);
    regs[0x1c] = regs[0x1f] = bits(16777215);
    regs[0x1e] = bits(264);
    regs[0x20] = regs[0x22] = bits(1);
    regs[0x25] = bits(-0.5f);
    auto& mem = g_state.xf_mem;
    mem[0] = mem[0x400] = bits(1);
    mem[5] = mem[10] = mem[0x404] = mem[0x408] = bits(-1);
    mem[0x603] = 0xffffffff;
    mem[0x60c] = bits(-0.75f);
}

static int center_x;
static uint32_t draw(bool normal = true, bool curved = false) {
    std::vector<uint32_t> fifo;
    for (auto v : {v3(-1, -1, 1), v3(1, -1, 1), v3(1, 1, 1), v3(-1, 1, 1)}) {
        for (auto f : {v.x, v.y, v.z}) fifo.push_back(GCN_BSWAP32(bits(f)));
        if (normal) for (auto f : {curved ? 0.8f * v.x : 0.f, 0.f, curved ? -0.6f : -1.f})
            fifo.push_back(GCN_BSWAP32(bits(f)));
        fifo.push_back(GCN_BSWAP32(0x4078c060u));
    }
    g_state.cp[0x50] = (1 << 9) | (normal << 11) | (1 << 13);
    ++g_state.cp_gen;
    renderer_draw({PRIM_QUADS, 0, 4, (uint8_t*)fifo.data(), normal ? 28u : 16u});
    auto& b = batch();
    if (xf_sync()) pack_all(b);
    else {
        layout_packed(b);
        transform_range(pending(), 0, pending().draws.size(), b);
    }
    const auto& state = b.states.back();
    const auto key = make_shader_key(state);
    const auto source = gen_pixel_shader(key);
    assert((source.find("gx_lit(") != std::string::npos) == bool(state.lighting));
    if (state.lighting) {
        auto hud = state;
        hud.lighting = 0;
        assert(!(make_shader_key(hud) == key));
        assert(gen_pixel_shader(make_shader_key(hud)).find("u_lights") == std::string::npos);
    }
    auto start = std::chrono::steady_clock::now();
    render_execute(b);
    // Resolve one pixel even when the real renderer selected multisampling.
    GLuint fbo, rb;
    glGenFramebuffers(1, &fbo);
    glBindFramebuffer(GL_DRAW_FRAMEBUFFER, fbo);
    glGenRenderbuffers(1, &rb);
    glBindRenderbuffer(GL_RENDERBUFFER, rb);
    glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, 1, 1);
    glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, rb);
    glDisable(GL_SCISSOR_TEST);
    glBlitFramebuffer(center_x, 264, center_x + 1, 265, 0, 0, 1, 1, GL_COLOR_BUFFER_BIT, GL_NEAREST);
    glBindFramebuffer(GL_READ_FRAMEBUFFER, fbo);
    uint8_t pixel[4]{};
    glReadPixels(0, 0, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
    glDeleteRenderbuffers(1, &rb);
    glDeleteFramebuffers(1, &fbo);
    assert(glGetError() == GL_NO_ERROR);
    fprintf(stderr, "center %d %d %d %d (%.1f ms)\n", pixel[0], pixel[1], pixel[2], pixel[3], ms_since(start));
    return rd32(pixel);
}

int main(int argc, char** argv) {
    CGLPixelFormatAttribute attributes[] = {kCGLPFAOpenGLProfile, (CGLPixelFormatAttribute)kCGLOGLPVersion_GL4_Core,
        kCGLPFAAllowOfflineRenderers, (CGLPixelFormatAttribute)0};
    CGLPixelFormatObj fmt;
    CGLContextObj ctx;
    GLint count;
    assert(CGLChoosePixelFormat(attributes, &fmt, &count) == kCGLNoError && count);
    assert(CGLCreateContext(fmt, nullptr, &ctx) == kCGLNoError);
    CGLReleasePixelFormat(fmt);
    assert(CGLSetCurrentContext(ctx) == kCGLNoError);
    fprintf(stderr, "renderer %s\n", glGetString(GL_RENDERER));
    GraphicsOptions options;
    for (int i = 1; i < argc; ++i) assert(options.parse(argv[i]) == 1);
    center_x = options.aspect.efb_width() / 2;
    render_set_shader_cache(getenv("TEST_PIXEL_CACHE"));
    render_init(1, options);
    assert(g_per_pixel == options.per_pixel);
    assert(packed_stride(8) == (g_per_pixel ? 136 : 116));
    setup();
    assert(draw() == (g_per_pixel ? 0xff8040c8 : 0x2c160bc8));
    auto& mem = g_state.xf_mem;
    auto& regs = g_state.xf_regs;
    if (g_per_pixel) {
        // A light write alone must split draws, even without any BP writes.
        mem[0x603] = 0xff00ffff;
        xf_mem_written(0x603);
        assert(draw() == 0xff0040c8 && batch().lights.size() == 2);
        assert(make_shader_key(batch().states[0]) == make_shader_key(batch().states[1]));
        assert(draw(false) == 0x2c000bc8 && !batch().states.back().lighting);
        regs[0x26] = 1;
        xf_reg_written(0x26);
        g_state.pixel_dirty = true;
        assert(draw() == 0x2c000bc8 && !batch().states.back().lighting);
        regs[0x26] = 0;
        xf_reg_written(0x26);
        g_state.pixel_dirty = true;
        // Slot 7, specular term and raw vertex material, independent alpha.
        mem[0x673] = 0xffffffff;
        for (auto i : {0x676, 0x677, 0x67c, 0x67f}) mem[i] = bits(1);
        xf_mem_written(0x673);
        regs[14] = 3 | (1 << 14) | (1 << 9);
        xf_reg_written(14);
        assert(draw() == 0x4078c0c8);
        regs[16] = 3 | (1 << 14) | (3 << 9);
        xf_reg_written(16);
        assert(draw() == 0x4078c060);
        assert(!(make_shader_key(batch().states.front()) == make_shader_key(batch().states.back())));
        regs[16] = 0;
        xf_reg_written(16);
        regs[14] = 2 | (1 << 2) | (2 << 7);
        xf_reg_written(14);
    }
    mem[0x603] = 0xffffffff;
    mem[0x60c] = bits(100000.f);
    xf_mem_written(0x603);
    assert(draw(true, true) == (g_per_pixel ? 0xff8040c8 : 0x994d26c8));
    PixelState state = batch().states.back();
    state.view_space = true;
    assert(!snapshot_lights(state));
    state.view_space = false;
    state.tex_is_efb[0] = 1;
    assert(!snapshot_lights(state));
    state.tex_is_efb[0] = 0;
    state.bp[0xc0] = state.bp[0xc1] = 0;
    assert(!snapshot_lights(state));
    CGLSetCurrentContext(nullptr);
    CGLReleaseContext(ctx);
}
