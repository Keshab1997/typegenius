#!/usr/bin/env python3
"""Rebuild assets/dict from FrequencyWords 2018 lists (content CC BY-SA 4.0).

Usage: python3 tool/build_dictionaries.py <dir with en.txt bn.txt hi.txt (50k lists)>
"""
import pathlib
import re
import sys

LIMIT = 30000
PATTERNS = {
    "en": r"[a-z]+(?:'[a-z]+)?",
    "bn": r"[\u0980-\u09e3\u09f0-\u09f1\u200c\u200d]+",
    "hi": r"[\u0900-\u0963\u0971-\u097f\u200c\u200d]+",
}
# Never offered as a suggestion (typing them still works).
BLOCKED = set("fuck fucking fucked fucker motherfucker shit bitch cunt dick pussy asshole bastard "
              "whore slut nigger nigga faggot cock".split())

src = pathlib.Path(sys.argv[1])
out = pathlib.Path(__file__).resolve().parents[1] / "android/app/src/main/assets/dict"
out.mkdir(parents=True, exist_ok=True)
for lang, pattern in PATTERNS.items():
    words = []
    for line in (src / f"{lang}.txt").read_text(encoding="utf-8").splitlines():
        parts = line.split()
        if len(parts) != 2 or int(parts[1]) < 3:
            continue
        word = parts[0]
        if len(word) <= 24 and word not in BLOCKED and re.fullmatch(pattern, word):
            words.append(word)
    words = words[:LIMIT]
    (out / f"{lang}.txt").write_text("\n".join(words) + "\n", encoding="utf-8")
    sys.stdout.write(f"{lang} {len(words)}\n")
(out / "LICENSE.txt").write_text(
    "Word lists derived from FrequencyWords by Hermit Dave "
    "(https://github.com/hermitdave/FrequencyWords), built from OpenSubtitles 2018.\n"
    "Changes: filtered by script, blocked words removed, truncated, counts dropped.\n"
    "Licence: CC BY-SA 4.0 (https://creativecommons.org/licenses/by-sa/4.0/).\n",
    encoding="utf-8")
