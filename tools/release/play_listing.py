"""Writes the Google Play listing's other languages from play/listing/zh-TW (docs/PLAY.md).

The listing is written in traditional Chinese, as the interface is, and by hand in English (en-US). zh-HK is the same words; zh-CN is turned into
simplified Chinese with the interface's own converter (tools/script/hans_strings.py: the mainland's words first, then
OpenCC's tables). Rerun it after changing zh-TW, and paste each folder's files into Play Console's store listing.

    python3 -I tools/release/play_listing.py
"""
import os
import shutil
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
sys.path.insert(0, os.path.join(ROOT, "tools", "script"))
import hans_strings  # noqa: E402

LISTING = os.path.join(ROOT, "play", "listing")
# What Play Console allows in each field, counted in characters.
LIMITS = {"title.txt": 30, "short_description.txt": 80, "full_description.txt": 4000}


def main():
    terms, opencc = {}, {}
    hans_strings.read_table(hans_strings.TERMS, terms, whole=True)
    for name in ("TSCharacters.txt", "TSPhrases.txt"):
        hans_strings.read_table(os.path.join(hans_strings.SCRIPT, name), opencc)
    convert = hans_strings.converter([terms, opencc])
    source = os.path.join(LISTING, "zh-TW")
    for lang in ("zh-HK", "zh-CN"):
        os.makedirs(os.path.join(LISTING, lang), exist_ok=True)
    for name, limit in LIMITS.items():
        with open(os.path.join(source, name), encoding="utf-8") as f:
            text = f.read()
        if len(text.strip()) > limit:
            print(f"zh-TW/{name} is {len(text.strip())} characters; Play takes {limit}", file=sys.stderr)
            return 1
        shutil.copyfile(os.path.join(source, name), os.path.join(LISTING, "zh-HK", name))
        with open(os.path.join(LISTING, "zh-CN", name), "w", encoding="utf-8") as f:
            f.write(convert(text))
    # en-US is written by hand (docs/ENGLISH.md), so it is only measured here.
    for name, limit in LIMITS.items():
        with open(os.path.join(LISTING, "en-US", name), encoding="utf-8") as f:
            length = len(f.read().strip())
        if length > limit:
            print(f"en-US/{name} is {length} characters; Play takes {limit}", file=sys.stderr)
            return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
