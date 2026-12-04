// Confere se uma SoundFont abre no TinySoundFont (o mesmo do app) e se guitarra distorcida, baixo e bateria
// (canal 10) produzem som. Uso: sf2_check arquivo.sf2
#define TSF_IMPLEMENTATION
#include "tsf.h"
#include <cmath>
#include <cstdio>
#include <vector>

static double rms(tsf* f, int channel, int program, bool drums, int key) {
    tsf_reset(f);
    tsf_channel_set_bank_preset(f, channel, drums ? 128 : 0, program);
    tsf_channel_note_on(f, channel, key, 0.9f);
    std::vector<float> buf(48000 * 2);
    tsf_render_float(f, buf.data(), 48000, 0);
    double s = 0;
    for (float v : buf) s += v * v;
    return std::sqrt(s / buf.size());
}

int main(int argc, char** argv) {
    if (argc < 2) return 2;
    tsf* f = tsf_load_filename(argv[1]);
    if (!f) { std::printf("FALHA: tsf_load_filename\n"); return 1; }
    tsf_set_output(f, TSF_STEREO_INTERLEAVED, 48000, 0.0f);
    tsf_set_max_voices(f, 256);
    tsf_channel_set_bank_preset(f, 9, 128, 0);
    std::printf("presets=%d\n", tsf_get_presetcount(f));
    struct T { const char* n; int ch; int prog; bool drums; int key; } tests[] = {
        {"Overdrive (29)", 0, 29, false, 52}, {"Distortion (30)", 0, 30, false, 52}, {"Baixo finger (33)", 1, 33, false, 40},
        {"Piano (0)", 2, 0, false, 60}, {"Bumbo (36)", 9, 0, true, 36}, {"Caixa (38)", 9, 0, true, 38},
        {"Chimbal (42)", 9, 0, true, 42}, {"Prato (49)", 9, 0, true, 49}};
    int bad = 0;
    for (auto& t : tests) {
        double r = rms(f, t.ch, t.prog, t.drums, t.key);
        std::printf("%-18s rms=%.4f %s\n", t.n, r, r > 1e-4 ? "ok" : "MUDO");
        if (r <= 1e-4) bad++;
    }
    tsf_close(f);
    return bad == 0 ? 0 : 1;
}
