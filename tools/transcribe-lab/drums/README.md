# Bancada de bateria (Etapa 7.4.11)

Gabarito de bateria medível sem `.gp` de bateria: levadas GM (bumbo, caixa, tons, chimbal/condução, pratos, viradas,
notas fantasmas) geradas **sobre a grade real** de cada música, renderizadas com TinySoundFont em dois kits diferentes
(GeneralUser GS e TimGM6mb), somadas aos stems reais (baixo, guitarra, voz, piano, outros) do Estúdio HD e separadas de
novo pelo HTDemucs HD — a mesma cadeia do app. Nada de áudio ou modelo entra no Git.

| Arquivo | Papel |
|---|---|
| `gen.py` / `gen_swing.py` | Levadas retas / suingadas e em tercinas na grade (`beats.txt` do `beatmap-lab`) |
| `render.c` | `gcc -O2 -I../../../app/src/main/cpp/third_party/tsf render.c -o render -lm` — canal 10 GM em mono 44,1 kHz |
| `sepmix.py` | Mixa com os stems reais e separa com o HTDemucs HD (`libtx.so` com `tx_job_source44`) |
| `adtof.py` | Porte numpy do front-end + ONNX + picos (paridade 1e-6 com o PyTorch) |
| `chunk.py` / `pp.py` | Inferência em blocos (igual ao app) e picos madmom + refratário + polifonia |
| `evald.py` / `final.py` | F1 por peça (±50 ms) e F1 de grade (semicolcheia + peça), antes × depois |
| `trip2.py` | Protótipo da grade por semínima (reta / tercina / sextina) |
