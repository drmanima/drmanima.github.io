#!/usr/bin/env python3
"""Puts own recordings into the finished app, before it is signed.

  python3 pack.py app.apk folder out.apk

The folder holds songs.json (the charts) and the audio files it names. They are not part of this public source.
Nothing else in the app changes. Everything that was stored uncompressed stays so, on a 4 byte boundary.
"""
import json, os, struct, sys, zipfile

apk, folder, out = sys.argv[1:4]
charts = json.load(open(os.path.join(folder, 'songs.json'), encoding='utf-8'))
files = ['songs.json'] + [c['file'] for c in charts.values()]
own = {'assets/www/own/' + f: open(os.path.join(folder, f), 'rb').read() for f in files}


def put(z, name, data, how, date):
    info = zipfile.ZipInfo(name, date)
    info.compress_type = how
    info.external_attr = 0o644 << 16
    if how == zipfile.ZIP_STORED:
        info.extra = b'\0' * (-(z.fp.tell() + 30 + len(name.encode())) % 4)
    z.writestr(info, data)


with zipfile.ZipFile(apk) as a, zipfile.ZipFile(out, 'w') as z:
    for e in a.infolist():
        if e.filename not in own:
            put(z, e.filename, a.read(e), e.compress_type, e.date_time)
    for name, data in own.items():
        put(z, name, data, zipfile.ZIP_STORED, (2024, 1, 1, 0, 0, 0))

with zipfile.ZipFile(out) as z:
    assert z.testzip() is None
    raw = open(out, 'rb').read()
    for e in z.infolist():
        if e.compress_type == zipfile.ZIP_STORED:
            n, x = struct.unpack('<HH', raw[e.header_offset + 26:e.header_offset + 30])
            assert (e.header_offset + 30 + n + x) % 4 == 0, e.filename
print(f'{len(charts)} recording(s) packed: ' + ', '.join(charts))
