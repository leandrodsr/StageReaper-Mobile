// V7.5 — regressão do vazamento no WAV: com a entrada conduzindo a gravação, quadros do barramento VS/Click
// anteriores ao take atual (sobras do take anterior no anel) não podem ser lidos. Roda no CI (host, g++).
#include "RecBusWindow.h"
#include <cstdio>

using namespace stagereaper;
static int fails = 0;
#define CHECK(c, msg) do { if (!(c)) { std::printf("FALHOU: %s\n", msg); ++fails; } } while (0)

int main() {
    const size_t ring = 65536;
    const int64_t guard = 8192;
    // Take anterior escreveu até o quadro 300000; o novo take começou a escrever no quadro 900000 (1 bloco de 192).
    const int64_t validStart = 900000;
    const int64_t end = 900192;
    // A entrada pede o quadro que soava ~100 ms antes (ida-e-volta): ainda não é deste take → silêncio
    CHECK(!recBusReadable(895200.0, validStart, end, ring, guard), "leu quadro de antes do take (vazamento)");
    // Antes do 1º bloco de saída do take: nada é legível
    CHECK(!recBusReadable(899000.0, -1, end, ring, guard), "leu sem nenhum bloco do take");
    // Quadros do próprio take: legíveis
    CHECK(recBusReadable(900000.0, validStart, end, ring, guard), "recusou o 1º quadro do take");
    CHECK(recBusReadable(900100.5, validStart, end, ring, guard), "recusou quadro do take");
    // Ainda não escrito e posição negativa: recusados
    CHECK(!recBusReadable(900191.5, validStart, end, ring, guard), "leu além do escrito");
    CHECK(!recBusReadable(-1.0, 0, end, ring, guard), "aceitou posição negativa");
    // Take longo: a guarda contra o callback de saída continua valendo
    CHECK(!recBusReadable(static_cast<double>(2000000 - 65536 + 100), 900000, 2000000, ring, guard), "leu região em sobrescrita");
    std::printf("[V7.5] barramento da gravação: %s\n", fails == 0 ? "sem vazamento de take anterior" : "FALHOU");
    return fails == 0 ? 0 : 1;
}
