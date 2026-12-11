#!/usr/bin/env python3
"""Pregled Java heap-a iz HPROF fajla (posle hprof-conv): klase po zauzeću i ko ih drži.

hprof.py FAJL [N]  -> histogram prvih N klasa + za najveće klase klase objekata koji ih drže (2 nivoa).
Samo za CI test (tools/nav-test), aplikacija ga ne koristi.
"""
import struct, sys
from collections import Counter, defaultdict

BASIC = {2: 0, 4: 1, 5: 2, 6: 4, 7: 8, 8: 1, 9: 2, 10: 4, 11: 8}  # 2 = objekat (veličina id-a)


def parse(path):
    data = open(path, "rb").read()
    end = data.index(b"\0")
    p = end + 1
    ids = struct.unpack_from(">I", data, p)[0]
    p += 12
    BASIC[2] = ids
    rid = (lambda o: struct.unpack_from(">I", data, o)[0]) if ids == 4 else (lambda o: struct.unpack_from(">Q", data, o)[0])
    strings, class_name = {}, {}
    class_info = {}  # id -> (super, instance fields [(type)], name)
    objs = {}  # id -> (class id or array marker, size)
    inst_data = {}  # id -> (offset, len) for instances
    obj_arrays = {}  # id -> (offset, n)
    n = len(data)
    while p < n:
        tag = data[p]; length = struct.unpack_from(">I", data, p + 5)[0]; p += 9
        body, p_end = p, p + length
        if tag == 0x01:
            strings[rid(body)] = data[body + ids:p_end].decode("utf-8", "replace")
        elif tag == 0x02:
            class_name[rid(body + 4)] = rid(body + 8 + ids)
        elif tag in (0x0C, 0x1C):
            q = body
            while q < p_end:
                st = data[q]; q += 1
                if st == 0xFF or st == 0x05 or st == 0x07 or st in (0x89, 0x8A, 0x8B, 0x8D, 0x90):
                    q += ids
                elif st == 0x01:
                    q += 2 * ids
                elif st in (0x02, 0x03, 0x8E):
                    q += ids + 8
                elif st in (0x04, 0x06):
                    q += ids + 4
                elif st == 0x08:
                    q += ids + 8
                elif st == 0x8C:
                    q += ids
                elif st == 0xFE:
                    q += 4 + ids
                elif st == 0x20:
                    cid = rid(q); sup = rid(q + ids + 4)
                    q += 7 * ids + 4
                    q += 4  # instance size
                    cp = struct.unpack_from(">H", data, q)[0]; q += 2
                    for _ in range(cp):
                        q += 2; t = data[q]; q += 1 + BASIC[t]
                    sf = struct.unpack_from(">H", data, q)[0]; q += 2
                    for _ in range(sf):
                        q += ids; t = data[q]; q += 1 + BASIC[t]
                    inf = struct.unpack_from(">H", data, q)[0]; q += 2
                    fields = []
                    for _ in range(inf):
                        fname = rid(q); t = data[q + ids]; q += ids + 1
                        fields.append((t, fname))
                    class_info[cid] = (sup, fields)
                elif st == 0x21:
                    oid = rid(q); cid = rid(q + ids + 4); ln = struct.unpack_from(">I", data, q + 2 * ids + 4)[0]
                    q += 2 * ids + 8
                    objs[oid] = (cid, ln + 16)
                    inst_data[oid] = (q, ln)
                    q += ln
                elif st == 0x22:
                    oid = rid(q); cnt = struct.unpack_from(">I", data, q + ids + 4)[0]; acid = rid(q + ids + 8)
                    q += 2 * ids + 8
                    objs[oid] = (("[]", acid), cnt * ids + 16)
                    obj_arrays[oid] = (q, cnt)
                    q += cnt * ids
                elif st == 0x23:
                    oid = rid(q); cnt = struct.unpack_from(">I", data, q + ids + 4)[0]; t = data[q + ids + 8]
                    q += ids + 9
                    sz = cnt * BASIC[t]
                    objs[oid] = (("prim", t), sz + 16)
                    q += sz
                elif st == 0xC3:
                    oid = rid(q); cnt = struct.unpack_from(">I", data, q + ids + 4)[0]; t = data[q + ids + 8]
                    q += ids + 9
                    objs[oid] = (("prim", t), cnt * BASIC[t] + 16)
                else:
                    raise ValueError(f"nepoznat podzapis {st:#x} na {q}")
        p = p_end
    names = {cid: strings.get(sid, "?") for cid, sid in class_name.items()}
    PRIM = {4: "boolean[]", 5: "char[]", 6: "float[]", 7: "double[]", 8: "byte[]", 9: "short[]", 10: "int[]", 11: "long[]"}

    def label(k):
        if isinstance(k, tuple):
            return PRIM.get(k[1], "?[]") if k[0] == "prim" else (names.get(k[1], "?") if names.get(k[1], "?").startswith("[") else names.get(k[1], "?") + "[]")
        return names.get(k, "?")

    return data, rid, ids, objs, inst_data, obj_arrays, class_info, label


def main():
    path = sys.argv[1]
    top = int(sys.argv[2]) if len(sys.argv) > 2 else 40
    data, rid, ids, objs, inst_data, obj_arrays, class_info, label = parse(path)
    size, count = Counter(), Counter()
    for oid, (k, sz) in objs.items():
        lab = label(k); size[lab] += sz; count[lab] += 1
    total = sum(size.values())
    print(f"UKUPNO {total / 1e6:.1f} MB u {len(objs)} objekata")
    for lab, sz in size.most_common(top):
        print(f"{sz / 1e6:8.2f} MB {count[lab]:9d}  {lab}")

    # Ko drži objekte: obrnute reference (samo klasa izvora), za najveće klase.
    def ref_fields(cid):
        out, off = [], 0
        while cid in class_info:
            sup, fields = class_info[cid]
            for t, _ in fields:
                if t == 2:
                    out.append(off)
                off += BASIC[t]
            cid = sup
        return out
    cache = {}
    inbound = defaultdict(list)
    for oid, (q, ln) in inst_data.items():
        cid = objs[oid][0]
        offs = cache.get(cid)
        if offs is None:
            offs = cache[cid] = ref_fields(cid)
        for o in offs:
            if o + ids <= ln:
                t = rid(q + o)
                if t in objs:
                    inbound[t].append(oid)
    for oid, (q, cnt) in obj_arrays.items():
        for i in range(cnt):
            t = rid(q + i * ids)
            if t and t in objs:
                inbound[t].append(oid)

    def holders(targets):
        c = Counter()
        srcs = defaultdict(set)
        for t in targets:
            for s in inbound.get(t, ()):
                lab = label(objs[s][0]); c[lab] += objs[t][1]; srcs[lab].add(s)
        return c, srcs

    skip = {"java.lang.String", "byte[]", "char[]", "java.lang.Object[]", "int[]", "long[]"}
    interesting = [lab for lab, _ in size.most_common(60) if lab not in skip][:12]
    by_label = defaultdict(list)
    for oid, (k, _) in objs.items():
        lab = label(k)
        if lab in interesting:
            by_label[lab].append(oid)
    for lab in interesting:
        c, srcs = holders(by_label[lab])
        print(f"\n== {lab} ({size[lab] / 1e6:.1f} MB, {count[lab]}) drže:")
        for h, sz in c.most_common(3):
            # Lanac najvećih držalaca naviše, do 7 nivoa.
            chain, objs_now = [f"{h} ({len(srcs[h])})"], srcs[h]
            for _ in range(7):
                c2, s2 = holders(objs_now)
                if not c2:
                    break
                up, _ = c2.most_common(1)[0]
                chain.append(f"{up} ({len(s2[up])})")
                objs_now = s2[up]
            print(f"   {sz / 1e6:7.2f} MB  " + "  <-  ".join(chain))

if __name__ == "__main__":
    main()
