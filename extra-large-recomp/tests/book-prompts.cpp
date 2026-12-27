#include "book-prompts.h"
#include <algorithm>
#include <cassert>
#include <cstdio>
#include <string_view>

using namespace book;
using namespace std::literals;
using Image = std::vector<std::vector<uint32_t>>;
static constexpr uint32_t paper = 0xffc2ebfd;

static Image render(uint64_t hash, int scale = 1) {
    auto page = identify(hash);
    assert(page);
    Image levels;
    for (int w=256*scale; w; w=scale==1 ? w/2 : 0) levels.emplace_back(w*w, paper);
    draw(*page,layout(),levels);
    return levels;
}

int main() {
    assert(!layout() && !text_labels().a && !identify(0));
    constexpr uint64_t ru=0xfdd4a018a4b0efd8, left=0x56a623bf8674d916, toc=0x94604c461e583583;
    set_input(Device::keyboard,"X","Z","Return","C","S","D","Q","W");
    auto k = text_labels();
    assert(k.a=="X"sv && k.b=="Z"sv && k.start=="ENTER"sv && k.l=="Q"sv && k.r=="W"sv);
    const auto normal = render(ru);
    assert(normal.size()==9);
    auto changed = [](uint32_t p) {return p != paper;};
    assert(std::none_of(normal[0].begin(), normal[0].begin()+220*256, changed));
    assert(std::any_of(normal[1].begin(),normal[1].end(),changed));
    auto previous = render(left);
    set_input(Device::keyboard,"X","Left","Return");
    assert(render(left)!=previous && render(ru)==normal);
    set_input(Device::playstation);
    auto ps = text_labels();
    assert(ps.a=="CROSS"sv && ps.b=="SQUARE"sv && ps.x=="CIRCLE"sv && ps.y=="TRIANGLE"sv);
    assert(ps.z=="R1"sv && ps.l=="L2"sv && ps.r=="R2"sv && ps.start=="OPTIONS"sv);
    auto square = render(left);
    auto cross = render(toc);
    assert(render(ru)!=normal);
    auto hd = render(ru,4);
    assert(hd.size()==1 && hd[0][235*4*1024+40*4]!=paper);
    set_input(Device::playstation,"lefttrigger","y","rightshoulder");
    assert(render(toc)!=cross && render(left)!=square);
    auto ger = render(0xdc75466060e1cfc8);
    for (int y=0;y<256;++y)
        assert(std::none_of(ger[0].begin()+256*y+166,ger[0].begin()+256*(y+1),changed));
    set_input(Device::xbox);
    auto xbox = render(ru);
    assert(text_labels().start=="MENU"sv);
    set_input(Device::switch_pad);
    assert(render(ru)!=xbox && text_labels().start=="PLUS"sv);
    for (auto s : {"Return","Right","Left","Up","Down","Space","Tab","Backspace","0","9","A","Z",
            "leftshoulder","rightshoulder","leftstick","rightstick","back","dpdown","unknown",""}) {
        set_input(Device::keyboard,s,s,s);
        render(ru);
    }
    set_input(Device::original);
    assert(!layout() && !text_labels().start);
    puts("PASS  button names, remaps, page bounds, missing arrow, 4x and native mipmaps");
}
