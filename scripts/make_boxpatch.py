#!/usr/bin/env python3
"""
Box Binary Delta Patch Generator (BOXP1 format).
Creates tiny gzip-compressed binary delta patches between two signed APKs.
Verified byte-for-byte via SHA-256 so APK Signature Scheme v2/v3 stays 100% valid.

Format (inside gzip stream):
  Header:
    - 5 bytes:  magic b"BOXP1"
    - 32 bytes: source APK SHA-256
    - 32 bytes: target APK SHA-256
    - 8 bytes:  target APK size (big-endian uint64)
  Ops:
    - 0x01 + u64(src_offset) + u32(length) : COPY length bytes from source[src_offset]
    - 0x02 + u32(length) + raw[length]     : LITERAL length bytes from patch stream
    - 0x00                                 : EOF
"""
import gzip
import hashlib
import mmap
import os
import struct
import sys
import zipfile
from collections import defaultdict

MAGIC = b"BOXP1"
CHUNK = 4096
WIN = 32
OP_EOF = 0
OP_COPY = 1
OP_LITERAL = 2


def sha256_file(path: str) -> bytes:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        while True:
            b = f.read(1024 * 1024)
            if not b:
                break
            h.update(b)
    return h.digest()


def build_index(src_mm: mmap.mmap, src_path: str) -> dict[bytes, list[int]]:
    """Index source APK at 4 KB boundaries + every ZIP local-header & payload offset."""
    idx: dict[bytes, list[int]] = defaultdict(list)
    src_len = len(src_mm)

    def add_pos(pos: int) -> None:
        if 0 <= pos <= src_len - WIN:
            key = src_mm[pos : pos + WIN]
            lst = idx[key]
            if len(lst) < 8:
                lst.append(pos)

    # 1. Exact ZIP entry offsets (catches shifted unchanged .so files at byte 0!)
    try:
        with zipfile.ZipFile(src_path, "r") as zf:
            for info in zf.infolist():
                add_pos(info.header_offset)
                # Local header is 30 + fname_len + extra_len; index payload start too
                off = info.header_offset
                if off + 30 <= src_len:
                    fn_len, ex_len = struct.unpack_from("<HH", src_mm, off + 26)
                    add_pos(off + 30 + fn_len + ex_len)
    except Exception:
        pass

    # 2. Fixed 4 KB grid across entire source file
    for pos in range(0, src_len - WIN + 1, CHUNK):
        add_pos(pos)

    return idx


def extend_match(src_mm: mmap.mmap, dst_mm: mmap.mmap, s_pos: int, d_pos: int) -> int:
    """Extend a matching run forward using fast 64 KB slice comparisons."""
    src_len = len(src_mm)
    dst_len = len(dst_mm)
    matched = 0
    step = 65536
    while s_pos + matched < src_len and d_pos + matched < dst_len:
        rem = min(step, src_len - (s_pos + matched), dst_len - (d_pos + matched))
        if src_mm[s_pos + matched : s_pos + matched + rem] == dst_mm[d_pos + matched : d_pos + matched + rem]:
            matched += rem
        else:
            # Binary search exact mismatch inside this block
            lo, hi = 0, rem
            while lo < hi:
                mid = (lo + hi + 1) // 2
                if src_mm[s_pos + matched : s_pos + matched + mid] == dst_mm[d_pos + matched : d_pos + matched + mid]:
                    lo = mid
                else:
                    hi = mid - 1
            matched += lo
            break
    return matched


def generate_patch(src_path: str, dst_path: str, out_path: str) -> None:
    src_sha = sha256_file(src_path)
    dst_sha = sha256_file(dst_path)
    dst_size = os.path.getsize(dst_path)

    with open(src_path, "rb") as sf, open(dst_path, "rb") as df:
        src_mm = mmap.mmap(sf.fileno(), 0, access=mmap.ACCESS_READ)
        dst_mm = mmap.mmap(df.fileno(), 0, access=mmap.ACCESS_READ)
        try:
            index = build_index(src_mm, src_path)

            # Also collect target ZIP entry payload starts so we align right on shifted files
            dst_anchors = set()
            try:
                with zipfile.ZipFile(dst_path, "r") as zf:
                    for info in zf.infolist():
                        off = info.header_offset
                        dst_anchors.add(off)
                        if off + 30 <= dst_size:
                            fn_len, ex_len = struct.unpack_from("<HH", dst_mm, off + 26)
                            dst_anchors.add(off + 30 + fn_len + ex_len)
            except Exception:
                pass
            sorted_anchors = sorted(a for a in dst_anchors if a < dst_size)
            anchor_i = 0

            ops: list[tuple] = []
            lit_start = 0
            pos = 0

            def flush_literal(end_pos: int) -> None:
                nonlocal lit_start
                if end_pos > lit_start:
                    ops.append((OP_LITERAL, lit_start, end_pos - lit_start))
                lit_start = end_pos

            while pos <= dst_size - WIN:
                key = dst_mm[pos : pos + WIN]
                candidates = index.get(key)
                best_len = 0
                best_src = -1
                if candidates:
                    for s_pos in candidates:
                        # Also check backward extension up to lit_start!
                        back = 0
                        max_back = min(pos - lit_start, s_pos)
                        while back < max_back and src_mm[s_pos - back - 1] == dst_mm[pos - back - 1]:
                            back += 1
                        fwd = extend_match(src_mm, dst_mm, s_pos, pos)
                        total = back + fwd
                        if total > best_len:
                            best_len = total
                            best_src = s_pos - back
                            best_back = back
                            best_fwd = fwd
                if best_len >= 64:
                    flush_literal(pos - best_back)
                    ops.append((OP_COPY, best_src, best_len))
                    pos += best_fwd
                    lit_start = pos
                    while anchor_i < len(sorted_anchors) and sorted_anchors[anchor_i] <= pos:
                        anchor_i += 1
                else:
                    # Step forward to next anchor or +256 bytes for speed
                    next_step = pos + 256
                    while anchor_i < len(sorted_anchors) and sorted_anchors[anchor_i] <= pos:
                        anchor_i += 1
                    if anchor_i < len(sorted_anchors) and sorted_anchors[anchor_i] < next_step:
                        pos = sorted_anchors[anchor_i]
                    else:
                        pos = next_step

            flush_literal(dst_size)

            with gzip.open(out_path, "wb", compresslevel=9) as gz:
                gz.write(MAGIC)
                gz.write(src_sha)
                gz.write(dst_sha)
                gz.write(struct.pack(">Q", dst_size))
                for op in ops:
                    if op[0] == OP_COPY:
                        _, s_off, length = op
                        while length > 0:
                            chunk = min(length, 0x7FFFFFFF)
                            gz.write(struct.pack(">BQI", OP_COPY, s_off, chunk))
                            s_off += chunk
                            length -= chunk
                    else:
                        _, d_off, length = op
                        while length > 0:
                            chunk = min(length, 1024 * 1024)
                            gz.write(struct.pack(">BI", OP_LITERAL, chunk))
                            gz.write(dst_mm[d_off : d_off + chunk])
                            d_off += chunk
                            length -= chunk
                gz.write(bytes([OP_EOF]))
        finally:
            src_mm.close()
            dst_mm.close()


def apply_patch_verify(src_path: str, patch_path: str) -> bytes:
    """Reference decoder (mirrors BoxDeltaPatcher.kt) to self-verify patch in CI."""
    src_sha_actual = sha256_file(src_path)
    out_sha = hashlib.sha256()
    total_written = 0
    with open(src_path, "rb") as sf, gzip.open(patch_path, "rb") as gz:
        magic = gz.read(5)
        assert magic == MAGIC, f"Bad magic: {magic!r}"
        src_sha_exp = gz.read(32)
        dst_sha_exp = gz.read(32)
        assert src_sha_actual == src_sha_exp, "Source SHA-256 mismatch"
        dst_size_exp = struct.unpack(">Q", gz.read(8))[0]
        while True:
            op_b = gz.read(1)
            assert len(op_b) == 1, "Unexpected EOF"
            op = op_b[0]
            if op == OP_EOF:
                break
            elif op == OP_COPY:
                s_off, length = struct.unpack(">QI", gz.read(12))
                sf.seek(s_off)
                rem = length
                while rem > 0:
                    buf = sf.read(min(rem, 65536))
                    assert len(buf) > 0, "Unexpected EOF in source"
                    out_sha.update(buf)
                    rem -= len(buf)
                total_written += length
            elif op == OP_LITERAL:
                (length,) = struct.unpack(">I", gz.read(4))
                rem = length
                while rem > 0:
                    buf = gz.read(min(rem, 65536))
                    assert len(buf) > 0, "Unexpected EOF in patch"
                    out_sha.update(buf)
                    rem -= len(buf)
                total_written += length
            else:
                raise ValueError(f"Unknown op: {op}")
        assert total_written == dst_size_exp, f"Size mismatch: {total_written} != {dst_size_exp}"
        assert out_sha.digest() == dst_sha_exp, "Target SHA-256 mismatch"
    return dst_sha_exp


if __name__ == "__main__":
    if len(sys.argv) != 4:
        print(f"Usage: {sys.argv[0]} <old.apk> <new.apk> <out.boxpatch>", file=sys.stderr)
        sys.exit(2)
    old_apk, new_apk, out_patch = sys.argv[1], sys.argv[2], sys.argv[3]
    generate_patch(old_apk, new_apk, out_patch)
    verified_sha = apply_patch_verify(old_apk, out_patch)
    new_sz = os.path.getsize(new_apk)
    patch_sz = os.path.getsize(out_patch)
    print(
        f"BOXP1 verified OK | new={new_sz/1048576:.2f} MB | patch={patch_sz/1048576:.2f} MB "
        f"({patch_sz*100/new_sz:.1f}%) | sha256={verified_sha.hex()[:16]}..."
    )
