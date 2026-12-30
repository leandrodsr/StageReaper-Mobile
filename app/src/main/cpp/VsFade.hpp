#pragma once
// v7.8b-2 — fade configurável do VS ao pausar (0 a 4 s). Ganho próprio, multiplicado no callback: o volume do usuário nunca é tocado.
//
// Um único estado atômico decide entre "cancelar" (tela) e "terminar" (áudio), então um Play no último instante do fade nunca
// se perde e um Stop nunca deixa o ganho preso. O lado do áudio não espera, não aloca e não trava; quem espera é a tela, só
// pelos poucos nanossegundos entre finishing() e closed().

#include <algorithm>
#include <atomic>
#include <cmath>
#include <thread>

namespace stagereaper {

class VsFade {
public:
    static constexpr int kDefaultMs = 500;    // pausa: 1 → 0
    static constexpr int kMaxMs = 4000;
    static constexpr int kCutMs = 5;          // 0 = corte seco, mas com esta micro-rampa para não estalar
    static constexpr double kInSec = 0.15;    // Play no meio do fade: volta do ganho atual até 1

    // ---- tela (qualquer thread menos a do áudio) ----
    /** Duração do PRÓXIMO fade (0..4000 ms). O que já está em curso segue com a dele. */
    void setDurationMs(int ms) { mNextMs.store(std::clamp(ms, 0, kMaxMs), std::memory_order_relaxed); }

    /** Começa o fade. false = já havia um. A duração vai DENTRO do estado: é a trava do valor, sem segunda variável. */
    bool request() {
        int idle = kIdle;
        const int ms = std::max(kCutMs, mNextMs.load(std::memory_order_relaxed));
        return mState.compare_exchange_strong(idle, ms, std::memory_order_acq_rel);
    }

    /** Cancela o fade em andamento. true = cancelou a tempo e o VS segue tocando; false = não havia fade ou ele acabou. */
    bool cancel() {
        for (;;) {
            int s = mState.load(std::memory_order_acquire);
            if (s == kIdle) return false;
            if (s > kIdle && mState.compare_exchange_weak(s, kIdle, std::memory_order_acq_rel)) return true;
            if (s == kClosing) std::this_thread::yield();
        }
    }

    bool active() const { return mState.load(std::memory_order_acquire) != kIdle; }

    // ---- callback de áudio ----
    /** Há ganho a aplicar (descendo ou voltando)? Fora disso o caminho do VS é o de sempre, bit a bit. */
    bool engaged() const { return mPos < 1.0 || mState.load(std::memory_order_relaxed) > kIdle; }

    /** Ganho desta amostra. [finished] = chegou a zero: quem chama para o VS e avisa com [closed]. */
    float next(double sampleRate, bool& finished) {
        finished = false;
        int fading = mState.load(std::memory_order_acquire);   // > 0 = descendo, e o valor é a duração em ms (nunca zero)
        if (fading > kIdle) {
            mPos = std::max(0.0, mPos - 1000.0 / (fading * sampleRate));
            // perder esta troca = a tela cancelou agora: a próxima amostra já sobe
            if (mPos <= 0.0) finished = mState.compare_exchange_strong(fading, kClosing, std::memory_order_acq_rel);
        } else {
            mPos = std::min(1.0, mPos + 1.0 / (kInSec * sampleRate));
        }
        return shape(mPos);
    }

    void closed() {
        mPos = 1.0;
        mState.store(kIdle, std::memory_order_release);
    }

    /** O VS parou ou foi rearmado (contagem, pré-roll): a próxima partida sai com ganho cheio. */
    void restore() { mPos = 1.0; }

    /** Curva em S: derivada zero nas duas pontas, sem quina audível no começo, no fim nem na inversão. */
    static float shape(double pos) { return static_cast<float>(0.5 - 0.5 * std::cos(3.14159265358979323846 * pos)); }

private:
    static constexpr int kIdle = 0;
    static constexpr int kClosing = -1;
    std::atomic<int> mState{kIdle};   // > 0 = descendo em tantos ms
    std::atomic<int> mNextMs{kDefaultMs};
    double mPos = 1.0;   // só o callback
};

/**
 * Emenda de 5 ms para o VS cortado no meio de um fade (Parar, seek, volta do loop, troca de faixa): o degrau entre a última
 * amostra e a nova decai até zero, sem estalo e sem sobra de DC. Só o callback usa.
 */
class CutTail {
public:
    void start(float stepL, float stepR, double sampleRate) {
        mL = stepL;
        mR = stepR;
        mTotal = mLeft = std::max(1, static_cast<int>(0.005 * sampleRate));
    }
    bool active() const { return mLeft > 0; }
    void add(float& l, float& r) {
        const float k = static_cast<float>(mLeft) / static_cast<float>(mTotal);
        l += mL * k;
        r += mR * k;
        --mLeft;
    }

private:
    float mL = 0.0f, mR = 0.0f;
    int mLeft = 0, mTotal = 1;
};

}  // namespace stagereaper
