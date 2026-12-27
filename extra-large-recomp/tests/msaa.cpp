// Standalone CGL test. Access the real renderer's private copy shader and EFB
// directly, so no frame capture hooks need to be exposed in production.
#include "gx/render_gl.cpp"
#include <OpenGL/OpenGL.h>
#include <cassert>

gx::Batch::~Batch() = default;
uint8_t* g_mem = nullptr;
std::atomic<uint32_t> g_vi_retrace_count{}, g_vi_xfb_addr{};
uint32_t vi_display_height() { return 480; }
std::atomic<bool> gx::g_renderer_writes_back{};
static std::vector<uint8_t> tile;
void gx::copy_writeback_done(uint32_t ticket, std::vector<uint8_t>&& bytes) {
    assert(ticket == 17);
    tile = std::move(bytes);
}
bool write_png(const char*, const uint8_t*, int, int) { std::abort(); }
void fatal(const char* fmt, ...) {
    va_list ap; va_start(ap, fmt); vfprintf(stderr, fmt, ap); va_end(ap);
    std::abort();
}

static void check_tile(bool depth, int expected, bool clear = false, uint32_t x = 88) {
    gx::EfbCopyCmd c{};
    c.src_x = x;
    c.src_y = 321;
    c.src_w = c.dst_w = 8;
    c.src_h = c.dst_h = 4;
    c.tex_id = depth ? 2 : 1;
    c.depth = depth;
    c.format = 8; // R8 or upper byte of the 24-bit Z value
    c.writeback = true;
    c.writeback_ticket = 17;
    c.clear = c.clear_color = c.clear_z = clear;
    c.clear_rgba = 0x300000ff;
    c.clear_z_value = 0xc00000;
    tile.clear();
    gx::do_efb_copy(c);
    assert(glGetError() == GL_NO_ERROR && tile.size() == 32);
    for (uint8_t v : tile) assert(abs(int(v) - expected) <= 1);
}

static void fill(float red) {
    glDisable(GL_SCISSOR_TEST);
    glClearColor(red, 0, 0, 1);
    glClearDepth(0.25);
    glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
}

int main(int argc, char** argv) {
    CGLPixelFormatAttribute attr[] = {kCGLPFAOpenGLProfile, CGLPixelFormatAttribute(kCGLOGLPVersion_GL4_Core), CGLPixelFormatAttribute(0)};
    CGLPixelFormatObj fmt;
    GLint n = 0;
    CGLContextObj ctx;
    if (CGLChoosePixelFormat(attr, &fmt, &n) || !n || CGLCreateContext(fmt, nullptr, &ctx)) {
        fprintf(stderr, "Offscreen CGL 4.1 required\n");
        return 1;
    }
    CGLDestroyPixelFormat(fmt);
    assert(CGLSetCurrentContext(ctx) == kCGLNoError);
    gx::GraphicsOptions opts;
    assert(argc == 2 && opts.parse(argv[1]) == 1);
    gx::render_init(1, opts);
    GLint samples = 0, limit = 0;
    glGetIntegerv(GL_SAMPLES, &samples);
    glGetIntegerv(GL_MAX_SAMPLES, &limit);
    assert(samples <= limit && (opts.msaa ? samples >= 2 : samples == 0));
    assert(glGetError() == GL_NO_ERROR);

    // Cover half the samples with white. Only a hardware resolve yields grey.
    fill(0);
    glViewport(0, 0, gx::EFB_W, gx::EFB_H);
    glBindVertexArray(gx::g_copy_vao);
    glUseProgram(gx::link(gx::compile(GL_VERTEX_SHADER, gx::glsl_header_with_clip() + gx::kCopyVS),
                          gx::compile(GL_FRAGMENT_SHADER, GCN_GLSL_VERSION "out vec4 o; void main(){o=vec4(1);}")));
    if (samples) {
        glEnable(GL_SAMPLE_MASK);
        glSampleMaski(0, (1u << (samples / 2)) - 1);
    }
    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
    glDisable(GL_SAMPLE_MASK);
    const int red = samples ? 128 : 255;
    check_tile(false, red);
    check_tile(true, 64);
    // Preserve both channels when resizing under a stale GX scissor.
    glEnable(GL_SCISSOR_TEST);
    glScissor(0, 0, 1, 1);
    gx::render_set_internal_scale(2);
    check_tile(false, red);
    check_tile(true, 64);
    GLint resized = 0;
    glGetIntegerv(GL_SAMPLES, &resized);
    assert(resized == samples);
    // Copy must see old samples. Clear only the copied tile on the live EFB.
    check_tile(false, red, true);
    check_tile(false, 48);
    check_tile(true, 192);
    check_tile(false, red, false, 96);
    check_tile(true, 64, false, 96);

    GLuint output, rb;
    glGenFramebuffers(1, &output);
    glBindFramebuffer(GL_FRAMEBUFFER, output);
    glGenRenderbuffers(1, &rb);
    glBindRenderbuffer(GL_RENDERBUFFER, rb);
    glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, 640, 480);
    glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, rb);
    assert(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE);
    gx::render_set_output_fbo(output);
    gx::render_set_window_size(640, 480);
    glBindFramebuffer(GL_FRAMEBUFFER, gx::efb_draw_fbo());
    gx::Batch batch;
    batch.cmds.resize(1);
    batch.cmds[0].type = gx::CmdType::Present;
    auto& c = batch.cmds[0].copy;
    c.src_w = c.dst_w = 640;
    c.src_h = c.dst_h = 480;
    auto pixel = [&](int y, int value) {
        uint8_t px[4]{};
        glBindFramebuffer(GL_READ_FRAMEBUFFER, output);
        glReadPixels(320, y, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, px);
        assert(glGetError() == GL_NO_ERROR && abs(int(px[0]) - value) <= 1);
    };
    fill(0.75f);
    glEnable(GL_SCISSOR_TEST);
    glScissor(0, 0, 1, 1);
    assert(gx::render_execute(batch));
    pixel(240, 191);
    // Two XFB strips with different source contents form a single frame.
    c.src_h = c.dst_h = 240;
    fill(0.25f);
    assert(gx::render_execute(batch));
    assert(gx::present_count() == 1);
    c.dest += c.dst_w * c.dst_h * 2;
    fill(1);
    assert(gx::render_execute(batch));
    assert(gx::present_count() == 2);
    pixel(360, 64);
    pixel(120, 255);
    printf("PASS  %s, GL_SAMPLES=%d (max %d), R8=%d, Z8=%d, resize, partial clear, presentation and XFB strips\n",
           argv[1], samples, limit, red, 64);
    CGLSetCurrentContext(nullptr);
    CGLDestroyContext(ctx);
}
