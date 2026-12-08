#!/usr/bin/env python3
"""v7.3 — guarda do DEX: roda o `dexdump` do Android SDK em todos os classes*.dex de um APK, confere a estrutura e mede
registers_size / insns_size de cada método do app (com.stagereaper.console.*). Falha (exit 1) se o dexdump acusar
erro ou se algum método passar dos limites. Testes JVM não passam pelo verificador do ART — este passo pega no CI o
método gigante que derrubou o Estúdio no S25 (VerifyError em StageScoreScreenKt.StudioTab).

uso: dex_guard.py <dexdump> <apk> [--max-registers N] [--max-insns N] [--report-only]
"""
import os, re, subprocess, sys, tempfile, zipfile

def main():
    args = sys.argv[1:]
    dexdump, apk = args[0], args[1]
    max_regs = int(args[args.index('--max-registers') + 1]) if '--max-registers' in args else 120
    max_insns = int(args[args.index('--max-insns') + 1]) if '--max-insns' in args else 3500
    report_only = '--report-only' in args
    rows, errors = [], []
    with tempfile.TemporaryDirectory() as tmp, zipfile.ZipFile(apk) as z:
        dexes = [n for n in z.namelist() if re.fullmatch(r'classes\d*\.dex', n)]
        for n in dexes:
            path = z.extract(n, tmp)
            p = subprocess.run([dexdump, path], capture_output=True, text=True, errors='replace')
            if p.returncode != 0 or 'Failure' in p.stderr or 'failed' in p.stderr.lower():
                errors.append(f'{n}: dexdump falhou ({p.returncode}): {p.stderr.strip()[:300]}')
            cls = name = None
            regs = None
            for line in p.stdout.splitlines():
                m = re.match(r"\s*Class descriptor\s*:\s*'L([^;]+);'", line)
                if m:
                    cls = m.group(1).replace('/', '.'); continue
                m = re.match(r"\s*name\s*:\s*'([^']+)'", line)
                if m:
                    name = m.group(1); regs = None; continue
                m = re.match(r"\s*registers\s*:\s*(\d+)", line)
                if m:
                    regs = int(m.group(1)); continue
                m = re.match(r"\s*insns size\s*:\s*(\d+)", line)
                if m and cls and cls.startswith('com.stagereaper.console') and regs is not None:
                    rows.append((regs, int(m.group(1)), f'{cls}.{name}'))
    if not rows:
        errors.append('nenhum método com.stagereaper.console encontrado no DEX (dexdump mudou de formato?)')
    rows.sort(reverse=True)
    print(f'[dex-guard] {os.path.basename(apk)}: {len(rows)} métodos do app; limites registers ≤ {max_regs}, insns ≤ {max_insns}')
    print('[dex-guard] top 15 por registradores:')
    for r, i, n in rows[:15]:
        print(f'  registers={r:4d} insns={i:6d}  {n}')
    print('[dex-guard] top 10 por instruções:')
    for r, i, n in sorted(rows, key=lambda x: -x[1])[:10]:
        print(f'  insns={i:6d} registers={r:4d}  {n}')
    over = [(r, i, n) for r, i, n in rows if r > max_regs or i > max_insns]
    for r, i, n in over:
        errors.append(f'acima do limite: registers={r} insns={i} {n}')
    if rows:
        print(f'[dex-guard] máximo: registers={rows[0][0]} ({rows[0][2]}), insns={max(x[1] for x in rows)}')
    if errors:
        print('\n'.join('[dex-guard] ERRO ' + e for e in errors))
        if not report_only:
            sys.exit(1)
    print('[dex-guard] OK' if not errors else '[dex-guard] (somente relatório)')

if __name__ == '__main__':
    main()
