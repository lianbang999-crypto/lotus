#!/usr/bin/env python3
"""
Make the voice pack: the model the phone runs to turn a recording into words on its own.

    # the model sherpa-onnx publishes (Apache-2.0; the same SenseVoice the service uses)
    curl -L -o sense-voice.tar.bz2 \
      https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17.tar.bz2
    tar xjf sense-voice.tar.bz2

    python3 -I tools/voice/make_voice_pack.py \
      --model sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17 \
      --out build/voice
    sh server/scripts/publish-voice.sh build/voice   # uploads to R2, voice.json last

Each file is gzipped on its own and named with the first 16 hex of the SHA-256 of what is inside
it, as the book packs are: a published name never stands for two different files, so the app may
keep one for ever. `voice.json` lists both with their sizes and hashes, which is what the app
checks before it puts anything in place (app/src/main/java/org/foyue/lotus/core/VoicePack.kt).

This writes nothing to the project and uploads nothing: the upload needs the project's own R2
credentials and is the step run by hand.
"""

import argparse
import gzip
import hashlib
import json
import os
import shutil

PACK_FORMAT = 1

# What the app looks for in the pack's folder, and what each one is called in the model's own
# folder. SenseVoice: one quantised model and its tokens; nothing else of the download is used.
WANTED = [
    ("model.int8.onnx", "model.int8.onnx", "onnx"),
    ("tokens.txt", "tokens.txt", "tokens"),
]


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 16), b""):
            h.update(chunk)
    return h.hexdigest()


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--model", required=True, help="the folder the model's own download unpacked to")
    p.add_argument("--out", required=True, help="where the pack and voice.json are written")
    p.add_argument("--id", default="sense-voice-2024-07-17", help="names this model and this version of it")
    p.add_argument("--name", default="SenseVoice", help="what 設定 calls it")
    args = p.parse_args()

    os.makedirs(args.out, exist_ok=True)
    files = []
    for wanted, source, kind in WANTED:
        path = os.path.join(args.model, source)
        if not os.path.isfile(path):
            raise SystemExit(f"{path} is not there: is --model the folder the download unpacked to?")
        digest = sha256_file(path)
        size = os.path.getsize(path)
        name = f"{args.id}-{digest[:16]}.{kind}.gz"
        target = os.path.join(args.out, name)
        if not os.path.exists(target):
            # mtime 0 so the same file always gzips to the same bytes.
            with open(path, "rb") as src, open(target, "wb") as raw:
                with gzip.GzipFile(fileobj=raw, mode="wb", mtime=0) as out:
                    shutil.copyfileobj(src, out, 1 << 20)
        files.append({
            "name": wanted,
            "file": name,
            "bytes": os.path.getsize(target),
            "size": size,
            "sha256": digest,
        })
        print(f"{name}: {os.path.getsize(target) / 1e6:.1f} MB down, {size / 1e6:.1f} MB on the phone")

    index = {"format": PACK_FORMAT, "model": {"id": args.id, "name": args.name, "files": files}}
    with open(os.path.join(args.out, "voice.json"), "w", encoding="utf-8") as f:
        json.dump(index, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print(f"voice.json: {sum(f['bytes'] for f in files) / 1e6:.1f} MB in all")


if __name__ == "__main__":
    main()
