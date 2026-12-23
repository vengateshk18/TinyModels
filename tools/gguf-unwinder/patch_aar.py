"""Point libgguf_lib.so's first DT_NEEDED at libtmunwd.so and add the shim to the AAR.

usage: python3 -I patch_aar.py IN.aar OUT.aar ABI=path/to/libtmunwd.so [ABI=...]

Only the DT_NEEDED string in libgguf_lib.so's .dynstr changes (libpdfium.so and
libtmunwd.so are both 12 bytes); every other AAR entry is copied unchanged and
in the original order. libtmunwd.so needs libpdfium.so itself, so pdfium still
loads and still provides the FPDF_* symbols.
"""
import struct
import sys
import zipfile

OLD = b"libpdfium.so"
SHIM = "libtmunwd.so"
assert len(OLD) == len(SHIM) == 12


def sections(data):
    shoff, = struct.unpack_from("<Q", data, 0x28)
    shentsize, shnum, _ = struct.unpack_from("<HHH", data, 0x3A)
    out = []
    for i in range(shnum):
        name, typ, flags, addr, off, size, link, info, align, entsize = \
            struct.unpack_from("<IIQQQQIIQQ", data, shoff + i * shentsize)
        out.append({"type": typ, "off": off, "size": size, "link": link, "entsize": entsize})
    return out


def patch_needed(data):
    data = bytearray(data)
    if data[:4] != b"\x7fELF" or data[4] != 2:
        raise SystemExit("libgguf_lib.so is not ELF64")
    secs = sections(data)
    dynamic = next(s for s in secs if s["type"] == 6)
    dynstr = secs[dynamic["link"]]
    needed = []
    for at in range(dynamic["off"], dynamic["off"] + dynamic["size"], 16):
        tag, val = struct.unpack_from("<qQ", data, at)
        if tag == 0:
            break
        if tag == 1:
            needed.append(val)

    def name(off):
        start = dynstr["off"] + off
        return bytes(data[start:data.index(0, start)])

    names = [name(v) for v in needed]
    if SHIM.encode() in names:
        raise SystemExit("libgguf_lib.so is already patched; start from the original AAR")
    if names.count(OLD) != 1:
        raise SystemExit(f"expected one DT_NEEDED {OLD!r}, found {names}")
    target = needed[names.index(OLD)]

    # Every string offset that points into the dynstr (DT_NEEDED/SONAME/RPATH,
    # dynsym names, version names) must not land inside "libpdfium.so", or the
    # in-place rewrite would rename something else too.
    refs = set(needed)
    for at in range(dynamic["off"], dynamic["off"] + dynamic["size"], 16):
        tag, val = struct.unpack_from("<qQ", data, at)
        if tag in (14, 15, 29):  # SONAME, RPATH, RUNPATH
            refs.add(val)
    for s in secs:
        if s["type"] == 11 and secs[s["link"]] is dynstr:
            for i in range(s["size"] // s["entsize"]):
                refs.add(struct.unpack_from("<I", data, s["off"] + i * s["entsize"])[0])
    shared = [r for r in refs if target < r < target + len(OLD)]
    if shared:
        raise SystemExit(f"{OLD!r} is tail-shared with other dynstr entries at {shared}")
    if data[dynstr["off"] + target + len(OLD)] != 0:
        raise SystemExit("unexpected dynstr layout")

    data[dynstr["off"] + target: dynstr["off"] + target + len(OLD)] = SHIM.encode()
    return bytes(data)


def main():
    src, dst, *shims = sys.argv[1:]
    shim_by_abi = dict(arg.split("=", 1) for arg in shims)
    with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, "w") as zout:
        abis_seen = set()
        for info in zin.infolist():
            data = zin.read(info)
            parts = info.filename.split("/")
            if len(parts) == 3 and parts[0] == "jni" and parts[2] == "libgguf_lib.so":
                abi = parts[1]
                if abi not in shim_by_abi:
                    raise SystemExit(f"no shim given for {abi}")
                data = patch_needed(data)
                abis_seen.add(abi)
            zout.writestr(info, data, compress_type=info.compress_type)
            if len(parts) == 3 and parts[0] == "jni" and parts[2] == "libgguf_lib.so":
                shim_info = zipfile.ZipInfo(f"jni/{parts[1]}/{SHIM}", date_time=info.date_time)
                shim_info.external_attr = info.external_attr
                shim_info.create_system = info.create_system
                with open(shim_by_abi[parts[1]], "rb") as f:
                    zout.writestr(shim_info, f.read(), compress_type=info.compress_type)
        missing = set(shim_by_abi) - abis_seen
        if missing:
            raise SystemExit(f"AAR has no libgguf_lib.so for {sorted(missing)}")


if __name__ == "__main__":
    main()
