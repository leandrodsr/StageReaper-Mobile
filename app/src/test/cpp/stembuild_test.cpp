// v7.2.1 — teste nativo (host, g++) da geração dos stems de reprodução: saída estéreo do Demucs em fluxo e
// 44,1 → 48 kHz com o resíduo em "Outros". Roda no CI (build.yml, "Testes nativos").
#include "StudioTranscribe.cpp"
#include <cstdio>
#include <cstdlib>
#include <string>
#include <vector>

using namespace stagereaper::tx;
static int fails = 0;
#define CHECK(c, msg) do { if (!(c)) { std::printf("FALHOU: %s\n", msg); ++fails; } } while (0)

static void writeS16(const std::string& p, const std::vector<int16_t>& v) {
    std::FILE* f = std::fopen(p.c_str(), "wb");
    std::fwrite(v.data(), 2, v.size(), f);
    std::fclose(f);
}
static std::vector<int16_t> readS16(const std::string& p) {
    std::vector<int16_t> v;
    std::FILE* f = std::fopen(p.c_str(), "rb");
    if (!f) return v;
    std::fseek(f, 0, SEEK_END);
    v.resize(static_cast<size_t>(std::ftell(f)) / 2);
    std::fseek(f, 0, SEEK_SET);
    if (std::fread(v.data(), 2, v.size(), f) != v.size()) v.clear();
    std::fclose(f);
    return v;
}
static int16_t q(double x) { return static_cast<int16_t>(std::lrint(std::max(-1.0, std::min(1.0, x)) * 32767.0)); }

int main() {
    const std::string dir = "/tmp/stembuild_test_";
    // 1) Saída estéreo em fluxo do DemucsJob: com a "rede" devolvendo a própria mistura, o arquivo estéreo
    //    reconstrói a mistura (sobreposição de janelas + desnormalização) e o mono continua o de sempre.
    {
        const int n = 44100 * 20;   // 20 s → 4 janelas com sobreposição
        StereoPcm mix;
        mix.sampleRate = 44100;
        mix.left.resize(static_cast<size_t>(n));
        mix.right.resize(static_cast<size_t>(n));
        for (int i = 0; i < n; ++i) {
            mix.left[static_cast<size_t>(i)] = 0.4f * std::sin(2 * 3.14159265 * 220.0 * i / 44100.0);
            mix.right[static_cast<size_t>(i)] = 0.3f * std::sin(2 * 3.14159265 * 330.0 * i / 44100.0);
        }
        const StereoPcm ref = mix;
        DemucsJob job(std::move(mix), 1);
        CHECK(job.setStereoSink({dir + "src0.s16"}), "não abriu a saída estéreo");
        const size_t seg = demucs::kSegment;
        std::vector<float> mixOut(seg * 2), spec(static_cast<size_t>(4) * demucs::kBins * demucs::kFrames), specIn(spec.size(), 0.f);
        for (int k = 0; k < job.segmentCount(); ++k) {
            job.prepare(k, mixOut.data(), spec.data());
            job.consume(k, specIn.data(), mixOut.data());   // fonte = a própria mistura (forma de onda), espectro zerado
        }
        CHECK(job.closeStereoSink(), "falha ao fechar a saída estéreo");
        const std::vector<int16_t> st = readS16(dir + "src0.s16");
        CHECK(st.size() == static_cast<size_t>(n) * 2, "saída estéreo com duração errada");
        double maxErr = 0.0;
        for (int i = 0; i < n && st.size() == static_cast<size_t>(n) * 2; ++i) {
            maxErr = std::max(maxErr, std::fabs(st[static_cast<size_t>(i) * 2] / 32767.0 - ref.left[static_cast<size_t>(i)]));
            maxErr = std::max(maxErr, std::fabs(st[static_cast<size_t>(i) * 2 + 1] / 32767.0 - ref.right[static_cast<size_t>(i)]));
        }
        CHECK(maxErr < 2e-4, "saída estéreo não reconstrói a fonte");
        const std::vector<float> mono = job.sourceMono44k(0);
        double monoErr = 0.0;
        for (int i = 0; i < n; ++i)
            monoErr = std::max(monoErr, std::fabs(mono[static_cast<size_t>(i)] - 0.5 * (ref.left[static_cast<size_t>(i)] + ref.right[static_cast<size_t>(i)])));
        CHECK(monoErr < 2e-4, "saída mono mudou com a estéreo ligada");
        std::printf("[v7.2.1] Demucs estéreo em fluxo: %d janelas, erro máx %.1e (L/R) e %.1e (mono de sempre)\n",
                    job.segmentCount(), maxErr, monoErr);
    }
    // 2) 44,1 → 48 kHz com resíduo: soma dos stems = VS amostra por amostra; stems alinhados ao VS
    {
        const int frames = 48000 * 6 + 17;
        std::vector<double> a(static_cast<size_t>(frames) * 2), b(a.size()), c(a.size());
        std::vector<int16_t> vs(a.size());
        for (int i = 0; i < frames; ++i) {
            const double t = i / 48000.0;
            for (int ch = 0; ch < 2; ++ch) {
                const size_t k = static_cast<size_t>(i) * 2 + static_cast<size_t>(ch);
                a[k] = 0.35 * std::sin(2 * 3.14159265 * (110.0 + 55 * ch) * t);     // "baixo"
                b[k] = 0.30 * std::sin(2 * 3.14159265 * (880.0 + 30 * ch) * t);     // "voz"
                c[k] = 0.25 * std::sin(2 * 3.14159265 * 3000.0 * t + ch);          // "outros"
                vs[k] = q(a[k] + b[k] + c[k]);
            }
        }
        writeS16(dir + "vs.pcm", vs);
        // Demucs devolve a 44,1 kHz: simula a saída reamostrando cada componente (como o app faz com o VS)
        const Resampler down(48000, 44100);
        auto to44 = [&](const std::vector<double>& x, const std::string& path) {
            std::vector<float> l(static_cast<size_t>(frames)), r(l.size());
            for (int i = 0; i < frames; ++i) { l[static_cast<size_t>(i)] = static_cast<float>(x[static_cast<size_t>(i) * 2]); r[static_cast<size_t>(i)] = static_cast<float>(x[static_cast<size_t>(i) * 2 + 1]); }
            std::vector<float> l4 = down.process(l.data(), l.size()), r4 = down.process(r.data(), r.size());
            std::vector<int16_t> o(l4.size() * 2);
            for (size_t i = 0; i < l4.size(); ++i) { o[i * 2] = q(l4[i]); o[i * 2 + 1] = q(r4[i]); }
            writeS16(path, o);
        };
        to44(a, dir + "a44.s16");
        to44(b, dir + "b44.s16");
        const std::vector<std::string> in44 = {dir + "a44.s16", dir + "unused.s16", dir + "b44.s16"};
        const std::vector<std::string> out48 = {dir + "a48.s16", dir + "o48.s16", dir + "b48.s16"};
        const int64_t clipped = buildPlaybackStems(in44, dir + "vs.pcm", out48, 1);
        CHECK(clipped == 0, "geração falhou ou saturou");
        const auto sa = readS16(out48[0]), so = readS16(out48[1]), sb = readS16(out48[2]);
        CHECK(sa.size() == vs.size() && so.size() == vs.size() && sb.size() == vs.size(), "stem com duração diferente do VS");
        int bad = 0;
        double errA = 0.0;
        for (size_t i = 0; i < vs.size() && sa.size() == vs.size(); ++i) {
            if (static_cast<int32_t>(sa[i]) + so[i] + sb[i] != vs[i]) ++bad;
            const size_t frame = i / 2;
            if (frame > 2000 && frame + 2000 < static_cast<size_t>(frames)) errA = std::max(errA, std::fabs(sa[i] / 32767.0 - a[i]));
        }
        CHECK(bad == 0, "soma dos stems ≠ VS");
        CHECK(errA < 5e-3, "stem a 48 kHz desalinhado do VS");
        CHECK(buildPlaybackStems({dir + "a44.s16"}, dir + "vs.pcm", {dir + "x.s16"}, 0) == -1, "aceitou 1 stem só");
        CHECK(buildPlaybackStems(in44, dir + "nao_existe.pcm", out48, 1) == -1, "aceitou VS ausente");
        std::printf("[v7.2.1] stems 48 kHz: %zu amostras, soma = VS (0 diferentes), baixo alinhado (erro máx %.1e)\n",
                    vs.size(), errA);
    }
    if (fails) { std::printf("%d falha(s)\n", fails); return 1; }
    std::printf("stembuild_test: OK\n");
    return 0;
}
