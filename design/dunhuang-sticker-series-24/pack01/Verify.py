from pathlib import Path
import hashlib,json,struct,sys,zlib
def inspect_png(path):
    data = path.read_bytes()
    assert data[:8] == b"\x89PNG\r\n\x1a\n", path
    offset, compressed, header = 8, bytearray(), None
    while offset < len(data):
        length = int.from_bytes(data[offset:offset + 4], "big")
        kind = data[offset + 4:offset + 8]
        body = data[offset + 8:offset + 8 + length]
        crc = int.from_bytes(data[offset + 8 + length:offset + 12 + length], "big")
        assert zlib.crc32(kind + body) & 0xffffffff == crc, (path, kind)
        if kind == b"IHDR":
            header = struct.unpack(">IIBBBBB", body)
        if kind == b"IDAT":
            compressed.extend(body)
        offset += length + 12
    width, height, depth, color_type, _, _, interlace = header
    assert (depth, color_type, interlace) == (8, 6, 0), (path, header)
    raw = zlib.decompress(compressed)
    stride = width * 4
    assert len(raw) == height * (stride + 1), path
    previous = bytearray(stride)
    rows = []
    def paeth(a, b, c):
        p = a + b - c
        ds = [abs(p - a), abs(p - b), abs(p - c)]
        return (a, b, c)[ds.index(min(ds))]
    for y in range(height):
        start = y * (stride + 1)
        method = raw[start]
        row = bytearray(raw[start + 1:start + 1 + stride])
        for x in range(stride):
            left = row[x - 4] if x >= 4 else 0
            above = previous[x]
            upper_left = previous[x - 4] if x >= 4 else 0
            if method == 1:
                row[x] = (row[x] + left) & 255
            elif method == 2:
                row[x] = (row[x] + above) & 255
            elif method == 3:
                row[x] = (row[x] + (left + above) // 2) & 255
            elif method == 4:
                row[x] = (row[x] + paeth(left, above, upper_left)) & 255
            else:
                assert method == 0, path
        rows.append(row)
        previous = row
    alpha = [row[3::4] for row in rows]
    assert all(value == 0 for value in alpha[0] + alpha[-1]), path
    assert all(row[0] == 0 and row[-1] == 0 for row in alpha), path
    opaque = sum(row.count(255) for row in alpha)
    clear = sum(row.count(0) for row in alpha)
    assert opaque > 0 and clear > 0, path
    return {
        "width": width, "height": height,
        "transparentPixels": clear, "opaquePixels": opaque,
        "sha256": hashlib.sha256(data).hexdigest(),
        "trueAlpha": True, "fourOuterEdgesTransparent": True,
    }

root=Path(sys.argv[1]); items=json.loads((root/'sources.json').read_text())['items']; outputs=[]
assert len(items)==24
for folder,size in [('individual',512),('individual-192',192)]:
 assert len(list((root/folder).glob('*.png')))==24
 for item in items:
  name=item['id']+'.png'; result=inspect_png(root/folder/name)
  assert (result['width'],result['height'])==(size,size)
  outputs.append(dict(file=folder+'/'+name,**result))
report={'verdict':'pass','method':'Independent standard-library PNG chunk CRC and RGBA scanline decoding','outputs':outputs,'preview_count':len(list((root/'preview').glob('*.png'))),'app_integrated':False}
(root/'verification.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
print(json.dumps({'verdict':'pass','pngs':len(outputs),'transparent_outer_edges':True},ensure_ascii=False))
