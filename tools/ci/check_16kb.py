#!/usr/bin/env python3
"""v7.8b-4: confere se as .so de um APK servem para aparelhos com páginas de 16 KB (exigência do Google Play).

Para cada lib/<abi>/*.so confere três coisas:
  1. ELF: todo segmento LOAD com p_align >= 2**14 e p_offset ≡ p_vaddr (mod p_align);
  2. RELRO: o GNU_RELRO termina em múltiplo de 16 KB, ou não sobra dado gravável na última página de 16 KB dele (guia oficial do
     Android, "Check the RELRO security flag"). Senão o linker deixaria esse dado só para leitura e o app cairia com SIGSEGV;
  3. ZIP: a .so está sem compressão e começa em múltiplo de 16 KB dentro do APK (igual ao `zipalign -c -P 16 4`).

`--allow-elf nome.so` libera SÓ as conferências 1 e 2, e só da lib citada. Se ela passar a cumprir a regra ou sair do APK,
o script falha de propósito: a exceção é temporária e tem de ser apagada do workflow.
"""
import argparse
import re
import struct
import sys
import zipfile

PAGE = 1 << 14
PT_LOAD, PT_GNU_RELRO, PF_W = 1, 0x6474E552, 2


def program_headers(so):
    if so[:4] != b"\x7fELF" or so[4] != 2 or so[5] != 1:
        raise ValueError("não é ELF de 64 bits little-endian")
    phoff = struct.unpack_from("<Q", so, 0x20)[0]
    size, count = struct.unpack_from("<HH", so, 0x36)
    for i in range(count):
        kind, flags, off, vaddr, _, _, memsz, align = struct.unpack_from("<IIQQQQQQ", so, phoff + i * size)
        yield kind, off, vaddr, memsz, align, flags


def check_elf(so):
    """(alinhamento mínimo dos LOAD, LOAD ok, texto do RELRO, RELRO ok)"""
    headers = list(program_headers(so))
    loads = [h for h in headers if h[0] == PT_LOAD]
    if not loads:
        raise ValueError("ELF sem segmento LOAD")
    load_ok = all(a >= PAGE and (off - vaddr) % a == 0 for _, off, vaddr, _, a, _ in loads)
    text, relro_ok = "sem RELRO", True
    for _, _, vaddr, memsz, _, _ in (h for h in headers if h[0] == PT_GNU_RELRO):
        end = vaddr + memsz
        page_end = -(-end // PAGE) * PAGE
        if end % PAGE == 0:
            text = "fim em 16 KB"
        elif any(flags & PF_W and v < page_end and v + m > end for _, _, v, m, _, flags in loads):
            text, relro_ok = f"dado gravável após 0x{end:x}", False
        else:
            text = f"0x{end:x}, sem dado depois"
    return min(h[4] for h in loads), load_ok, text, relro_ok


def data_offset(apk, info):
    """Início dos dados no APK. O campo extra do cabeçalho local pode ser diferente do que está no diretório central."""
    apk.seek(info.header_offset + 26)
    name, extra = struct.unpack("<HH", apk.read(4))
    return info.header_offset + 30 + name + extra


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("apk")
    ap.add_argument("--allow-elf", action="append", default=[], metavar="LIB.so")
    args = ap.parse_args()

    errors, seen = [], set()
    print(f"### Páginas de 16 KB: {args.apk}\n")
    print("| .so | Bytes | LOAD | GNU_RELRO | ZIP | Resultado |\n|---|---|---|---|---|---|")
    with zipfile.ZipFile(args.apk) as z, open(args.apk, "rb") as raw:
        libs = [i for i in z.infolist() if re.fullmatch(r"lib/[^/]+/[^/]+\.so", i.filename)]
        for info in sorted(libs, key=lambda i: i.filename):
            lib = info.filename.rsplit("/", 1)[1]
            seen.add(lib)
            try:
                align, load_ok, relro, relro_ok = check_elf(z.read(info))
            except (ValueError, struct.error) as e:
                errors.append(f"{lib}: {e}")
                print(f"| `{lib}` | {info.file_size} | ? | ? | ? | ❌ {e} |")
                continue
            stored = info.compress_type == zipfile.ZIP_STORED
            offset = data_offset(raw, info)
            zip_ok = stored and offset % PAGE == 0
            elf_ok, allowed = load_ok and relro_ok, lib in args.allow_elf
            if not zip_ok:
                errors.append(f"{lib}: {'fora do limite de 16 KB no APK' if stored else 'comprimida no APK'}")
            if not elf_ok and not allowed:
                errors.append(f"{lib}: ELF fora de 16 KB (LOAD 0x{align:x}, RELRO {relro})")
            if elf_ok and allowed:
                errors.append(f"{lib}: já cumpre 16 KB; tire o --allow-elf do workflow")
            result = "❌ falha" if not zip_ok or not (elf_ok or allowed) else "✅ ok" if elf_ok else "⚠️ exceção temporária"
            print(f"| `{lib}` | {info.file_size} | 0x{align:x} {'✅' if load_ok else '❌'} | {relro} {'✅' if relro_ok else '❌'} "
                  f"| {'0x%x' % offset if stored else 'comprimida'} {'✅' if zip_ok else '❌'} | {result} |")
    if not seen:
        errors.append("nenhuma .so encontrada no APK")
    errors += [f"{lib}: está no --allow-elf mas não está no APK; tire do workflow" for lib in args.allow_elf if lib not in seen]
    print()
    for e in errors:
        print(f"::error::16 KB: {e}")
    print(f"16 KB: {len(seen)} libs, {len(errors)} erro(s), {len(args.allow_elf)} exceção(ões)")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
