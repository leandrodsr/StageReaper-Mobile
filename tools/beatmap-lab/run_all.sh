#!/usr/bin/env bash
# Bancada do detector e do motor no host (Linux/macOS com g++ e ffmpeg).
# Uso: ./run_all.sh [faixa1.mp3 faixa2.mp3 ...]
set -euo pipefail
cd "$(dirname "$0")"
CPP=../../app/src/main/cpp
ENGINE="$CPP/AudioEngine.cpp $CPP/StudioSynth.cpp"   # v7.0: o motor usa o runtime do Estúdio
mkdir -p build
g++ -O2 -std=c++17 -I"$CPP" synth_suite.cpp -o build/synth_suite
g++ -O2 -std=c++17 -I"$CPP" run_real.cpp -o build/run_real
g++ -O2 -std=c++17 -Istub -I"$CPP" -isystem "$CPP/third_party" engine_sim.cpp $ENGINE -o build/engine_sim -lpthread
g++ -O1 -g -std=c++17 -fsanitize=address,undefined -fno-omit-frame-pointer -Istub -I"$CPP" -isystem "$CPP/third_party" engine_stress.cpp $ENGINE -o build/stress_asan -lpthread
g++ -O1 -g -std=c++17 -fsanitize=thread -Istub -I"$CPP" -isystem "$CPP/third_party" engine_stress.cpp $ENGINE -o build/stress_tsan -lpthread

echo "== Cenários sintéticos (Etapa 2 + 6/8 + pré-roll)"; build/synth_suite
echo "== Motor ponta a ponta (Oboe simulado)"; build/engine_sim
echo "== Estresse ASan/UBSan"; build/stress_asan
echo "== Estresse TSan"; TSAN_OPTIONS="suppressions=tsan.supp halt_on_error=1" build/stress_tsan

for mp3 in "$@"; do
  pcm="build/$(basename "${mp3%.*}").pcm"
  ffmpeg -v error -y -i "$mp3" -ar 48000 -ac 2 -f s16le "$pcm"
  echo "== $(basename "$mp3")"
  DUMP="$pcm.beats" build/run_real "$pcm" 2
  python3 -I drift.py "$pcm" 2 "$pcm.beats" | head -1
done
