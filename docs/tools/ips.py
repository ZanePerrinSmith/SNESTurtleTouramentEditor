"""IPS patch writing and applying, shared by slot_patch.py and demo_move.py.

IPS: "PATCH", then records, then "EOF".  A record is a 3-byte big-endian file offset and a 2-byte size followed by
that many bytes, or size 0 followed by a 2-byte run length and one byte to repeat (RLE).  Offsets must stay below
16 MiB and can't be $454F46 ("EOF"); a 4 MiB ROM never gets there.  Bytes past the end of the original file are
simply written, which is how the 2 MiB -> 4 MiB expansion travels in the patch.
"""

MAX_RECORD = 0xFFFF
MIN_RLE = 16            # shorter repeats go in normal records


def make_ips(orig, new):
    if len(new) < len(orig):
        raise ValueError('the patched ROM is shorter than the original; IPS would need the truncation extension')
    out = bytearray(b'PATCH')

    def same(k):
        return k < len(orig) and orig[k] == new[k]

    def record(offset, data=None, run=0, value=0):
        if offset >= 0x1000000 or offset == 0x454F46:
            raise ValueError('offset $%06X can not be written in IPS' % offset)
        out.extend(offset.to_bytes(3, 'big'))
        if data is not None:
            out.extend(len(data).to_bytes(2, 'big'))
            out.extend(data)
        else:
            out.extend(b'\x00\x00')
            out.extend(run.to_bytes(2, 'big'))
            out.append(value)

    i, n = 0, len(new)
    while i < n:
        if same(i):
            i += 1
            continue
        j = i                                   # [i, j) differs, at most one record long
        while j < n and not same(j) and j - i < MAX_RECORD:
            j += 1
        k = i
        while k < j:
            r = k
            while r < j and new[r] == new[k]:
                r += 1
            if r - k >= MIN_RLE:
                record(k, run=r - k, value=new[k])
                k = r
                continue
            s = k                               # literal bytes up to the next long repeat
            while k < j:
                r = k
                while r < j and new[r] == new[k]:
                    r += 1
                if r - k >= MIN_RLE:
                    break
                k = r
            record(s, data=bytes(new[s:k]))
        i = j
    out.extend(b'EOF')
    return bytes(out)


def apply_ips(orig, patch):
    if patch[:5] != b'PATCH':
        raise ValueError('not an IPS patch')
    d = bytearray(orig)
    p = 5
    while patch[p:p + 3] != b'EOF':
        off = int.from_bytes(patch[p:p + 3], 'big')
        size = int.from_bytes(patch[p + 3:p + 5], 'big')
        p += 5
        if size:
            data = patch[p:p + size]
            p += size
        else:
            run = int.from_bytes(patch[p:p + 2], 'big')
            data = bytes([patch[p + 2]]) * run
            p += 3
        if len(d) < off + len(data):
            d.extend(b'\x00' * (off + len(data) - len(d)))
        d[off:off + len(data)] = data
    return d


def write_patch(orig, new, path):
    """Writes the IPS that turns orig into new, checks it reproduces new exactly, returns its size."""
    if not path.lower().endswith('.ips'):
        raise SystemExit('the output must be an .ips patch file, not a ROM: ' + path)
    patch = make_ips(orig, new)
    if apply_ips(orig, patch) != new:
        raise SystemExit('internal error: the patch does not reproduce the ROM')
    with open(path, 'wb') as f:
        f.write(patch)
    return len(patch)
