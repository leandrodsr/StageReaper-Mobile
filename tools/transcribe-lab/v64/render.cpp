// Renderizador de gabarito: eventos "t ch tipo a b" (tipo: P=programa a, N=nota a vel b, O=nota a desliga,
// W=pitch wheel a (0..16383), R=faixa do pitch wheel a semitons). Saída: f32 mono 44,1 kHz.
#define TSF_IMPLEMENTATION
#include "tsf.h"
#include <cstdio>
#include <vector>
#include <algorithm>
struct E { double t; int ch; char k; int a; int b; };
int main(int argc, char** argv) {
    if (argc < 5) return 2;
    tsf* f = tsf_load_filename(argv[1]); if (!f) return 1;
    tsf_set_output(f, TSF_MONO, 44100, 0.0f); tsf_set_max_voices(f, 128);
    FILE* in = std::fopen(argv[2], "r"); std::vector<E> ev; E e{};
    while (std::fscanf(in, "%lf %d %c %d %d", &e.t, &e.ch, &e.k, &e.a, &e.b) == 5) ev.push_back(e);
    std::fclose(in);
    std::stable_sort(ev.begin(), ev.end(), [](const E& x, const E& y) { return x.t < y.t; });
    double dur = std::atof(argv[4]); long total = (long)(dur * 44100); std::vector<float> out(total, 0.f);
    long pos = 0; size_t i = 0;
    while (pos < total) {
        while (i < ev.size() && (long)(ev[i].t * 44100) <= pos) {
            const E& x = ev[i++];
            if (x.k == 'P') tsf_channel_set_presetnumber(f, x.ch, x.a, x.ch == 9);
            else if (x.k == 'N') tsf_channel_note_on(f, x.ch, x.a, x.b / 127.f);
            else if (x.k == 'O') tsf_channel_note_off(f, x.ch, x.a);
            else if (x.k == 'W') tsf_channel_set_pitchwheel(f, x.ch, x.a);
            else if (x.k == 'R') tsf_channel_set_pitchrange(f, x.ch, (float)x.a);
        }
        long next = i < ev.size() ? std::min(total, (long)(ev[i].t * 44100)) : total;
        long n = std::max(1L, std::min(next - pos, 64L));
        tsf_render_float(f, out.data() + pos, (int)n, 0); pos += n;
    }
    FILE* o = std::fopen(argv[3], "wb"); std::fwrite(out.data(), 4, out.size(), o); std::fclose(o);
}
