#pragma once
#include "render.h"
#include <algorithm>
#include <cmath>
#include <cstring>
#include <unordered_map>
#include <unordered_set>

namespace gx {
// Cadence uses VI fields, never wall time to advance the game. Keep fractional
// slots (e.g. 144 / 60) between pairs of frames, but never catch up a long gap.
struct Cadence {
    unsigned remainder = 0;
    unsigned slices(unsigned target, unsigned fields) {
        if (!target || !fields || fields > 2) {
            remainder = 0;
            return 1;
        }
        const unsigned units = target * fields + remainder;
        remainder = units % 60;
        return std::max(1u, units / 60);
    }
};

// Only the positions in the GL upload change. GX commands, XF vertices, HUD
// coordinates and guest memory retain the exact values from the new frame.
class FrameMotion {
    struct Span {
        const GpuVertex* from;
        const GpuVertex* to;
        uint8_t* dst;
        uint32_t count, stride;
    };
    std::vector<Span> spans;

    static bool world(const Batch& b, const Cmd& c) {
        if (c.type != CmdType::Draw || c.prim || c.vcount < 3) return false;
        const auto& s = b.states[c.state];
        return !s.view_space && s.proj[6] == 0 && s.viewport[0] == 320;
    }

    static uint64_t key(const Batch& b, const Cmd& c) {
        const auto& s = b.states[c.state];
        return (uint64_t(s.tex_id[0]) << 32) | c.vcount;
    }

    static bool same_mesh(const Batch& a, const Cmd& p, const Batch& b, const Cmd& q) {
        if (p.count != q.count || p.vcount != q.vcount) return false;
        const auto& x = a.states[p.state];
        const auto& y = b.states[q.state];
        if (x.tag != y.tag || x.num_texgens != y.num_texgens ||
            std::memcmp(x.proj, y.proj, sizeof x.proj) ||
            std::memcmp(x.viewport, y.viewport, sizeof x.viewport) ||
            std::memcmp(x.tex_id, y.tex_id, sizeof x.tex_id)) return false;
        for (uint32_t j = 0; j < q.count; ++j)
            if (a.indices[p.first+j] - p.vfirst != b.indices[q.first+j] - q.vfirst) return false;
        return true;
    }

public:
    // A replay must start from a cleared EFB and cannot read a previous frame's
    // copies or return intermediate pixels to the CPU.
    static bool replayable(const Batch& b, unsigned height) {
        const auto n = b.cmds.size();
        if (n < 3 || b.cmds[n-2].type != CmdType::Present ||
            b.cmds.back().type != CmdType::EfbCopy) return false;
        const auto& out = b.cmds.back().copy;
        if (!out.to_xfb || !out.clear || !out.clear_color || !out.clear_z ||
            out.src_x || out.src_y || out.src_w != 640 || out.dst_h < height) return false;
        std::unordered_set<uint32_t> copies;
        for (size_t i = 0; i + 2 < n; ++i) {
            const auto& c = b.cmds[i];
            if (c.type == CmdType::EfbCopy) {
                if (c.copy.writeback || c.copy.to_xfb) return false;
                copies.insert(c.copy.tex_id);
            } else if (c.type == CmdType::Draw) {
                const auto& s = b.states[c.state];
                for (int j = 0; j < 8; ++j)
                    if (s.tex_is_efb[j] && !copies.count(s.tex_id[j])) return false;
            } else return false;
        }
        return true;
    }

    bool prepare(const Batch& a, Batch& b, unsigned height) {
        spans.clear();
        if (!replayable(a, height) || !replayable(b, height)) return false;
        const auto& old = a.cmds.back().copy;
        const auto& now = b.cmds.back().copy;
        if (old.src_h != now.src_h || old.clear_rgba != now.clear_rgba ||
            old.clear_z_value != now.clear_z_value) return false;

        // Prefer unchanged draw order. If culling changed it, only accept a
        // unique match with the same material, topology and vertex provenance.
        std::unordered_map<uint64_t, const Cmd*> by_material;
        size_t before = 0, after = 0, matched = 0;
        for (const auto& p : a.cmds) if (world(a, p)) {
            before += p.vcount;
            auto [it, fresh] = by_material.emplace(key(a,p), &p);
            if (!fresh) it->second = nullptr;
        }
        if (!before) return false;
        for (size_t i = 0; i < b.cmds.size(); ++i) {
            const auto& q = b.cmds[i];
            if (!world(b, q)) continue;
            after += q.vcount;
            const Cmd* p = i < a.cmds.size() ? &a.cmds[i] : nullptr;
            if (!p || !world(a,*p) || !same_mesh(a,*p,b,q)) {
                const auto it = by_material.find(key(b,q));
                if (it == by_material.end() || !(p = it->second) || !same_mesh(a,*p,b,q)) continue;
            }
            const auto* x = a.verts.data() + p->vfirst;
            const auto* y = b.verts.data() + q.vfirst;
            bool safe = true, moving = false;
            for (uint32_t j = 0; j < q.vcount && safe; ++j) {
                if (x[j].src_idx != y[j].src_idx) { safe = false; break; }
                const float depth = std::max(1.f, std::abs(y[j].pos[2]));
                for (int axis = 0; axis < 3; ++axis) {
                    const float delta = std::abs(x[j].pos[axis] - y[j].pos[axis]);
                    if (!std::isfinite(delta) || delta > depth * 0.2f) safe = false;
                    if (delta > depth * 0.0001f) moving = true;
                }
            }
            if (!safe) continue;
            matched += q.vcount;
            if (!moving) continue;
            const auto stride = packed_stride(draw_ntex(b.states[q.state]));
            const auto first = int64_t(q.vfirst) + q.base_vertex;
            if (first < 0 || uint64_t(first + q.vcount) * stride > b.packed.size()) return false;
            spans.push_back({x, y, b.packed.data() + first * stride, q.vcount, stride});
        }
        return !spans.empty() && matched * 4 >= 3 * std::max(before, after);
    }

    void sample(float t) const {
        for (const auto& s : spans) {
            for (uint32_t j = 0; j < s.count; ++j) {
                auto* dst = s.dst + j * s.stride;
                const auto* pos = s.to[j].pos;
                if (t == 1.f) { std::memcpy(dst, pos, sizeof s.to[j].pos); continue; }
                float out[3];
                for (int i = 0; i < 3; ++i)
                    out[i] = s.from[j].pos[i] + t * (pos[i] - s.from[j].pos[i]);
                std::memcpy(dst, out, sizeof out);
            }
        }
    }
};
}
