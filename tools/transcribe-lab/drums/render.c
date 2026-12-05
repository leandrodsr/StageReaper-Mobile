// Renderiza eventos de bateria GM (canal 10) com TinySoundFont: render <sf2> <eventos.txt> <saida.f32> <segundos>
#define TSF_IMPLEMENTATION
#include "tsf.h"
#include <stdio.h>
#include <stdlib.h>
int main(int c, char** v) {
    tsf* f = tsf_load_filename(v[1]); if (!f) { fprintf(stderr, "sf2\n"); return 1; }
    const int sr = 44100; tsf_set_output(f, TSF_MONO, sr, 0.0f);
    tsf_channel_set_bank_preset(f, 9, 128, 0);
    FILE* e = fopen(v[2], "r"); double t; int n, vel; int cap = 1 << 16, m = 0;
    double* T = malloc(sizeof(double) * cap); int* N = malloc(sizeof(int) * cap); int* V = malloc(sizeof(int) * cap);
    while (fscanf(e, "%lf %d %d", &t, &n, &vel) == 3) { T[m] = t; N[m] = n; V[m] = vel; m++; }
    long total = (long)(atof(v[4]) * sr); float* out = calloc(total, sizeof(float));
    long pos = 0; int k = 0;
    while (pos < total) {
        long next = k < m ? (long)(T[k] * sr) : total; if (next > total) next = total;
        if (next > pos) { tsf_render_float(f, out + pos, (int)(next - pos), 0); pos = next; }
        while (k < m && (long)(T[k] * sr) <= pos) { tsf_channel_note_on(f, 9, N[k], V[k] / 127.0f); k++; }
        if (k >= m && pos < total) { tsf_render_float(f, out + pos, (int)(total - pos), 0); pos = total; }
    }
    FILE* o = fopen(v[3], "wb"); fwrite(out, sizeof(float), total, o); fclose(o); return 0;
}
