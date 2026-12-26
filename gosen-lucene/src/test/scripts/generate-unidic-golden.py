#!/usr/bin/env python3
# Licensed to the Apache Software Foundation (ASF) under one or more
# contributor license agreements.  See the NOTICE file distributed with
# this work for additional information regarding copyright ownership.
# The ASF licenses this file to You under the Apache License, Version 2.0
# (the "License"); you may not use this file except in compliance with
# the License.  You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
"""Generates golden/unidic/mecab-reference.golden.txt from MeCab + UniDic.

Run by hand only; the Gradle build never calls this script. See
gosen-lucene/src/test/resources/golden/README.md for the column mapping and rules.

  generate-unidic-golden.py --dicdir DIR           compare with the committed file (default)
  generate-unidic-golden.py --dicdir DIR --write   overwrite the committed file

Requires Python 3.9+ (standard library only) and MeCab 0.996.
"""

import argparse
import csv
import difflib
import hashlib
import os
import pathlib
import re
import subprocess
import sys

GOLDEN_DIR = pathlib.Path(__file__).resolve().parents[1] / "resources" / "golden"
CORPUS = GOLDEN_DIR / "corpus.txt"
EXPECTED = GOLDEN_DIR / "unidic" / "mecab-reference.golden.txt"

MECAB_VERSION = "mecab of 0.996"
# The files MeCab reads at run time, from the official unidic-cwj-202512.zip.
DICTIONARY_SHA256 = {
    "sys.dic": "9a512d20024f2fdcffe9922948f020c710e78083c163e7c6be48c2a2a401153a",
    "matrix.bin": "89d66ff216f5f9a00764cff2ec3e31818ac06c2f80c72050feb15d8fcf84a623",
    "char.bin": "8e4120cf1b5edeb715e7ea0856874fc0c2e6d22832b12bb9b0115eea5ef4d789",
    "unk.dic": "dbb46a63b728e6cc2dfe38503faa3357567c00ada5656ba6941b322a9f70dfc7",
    "dicrc": "2740e82083ff5da971b0cf8da2e2a82769d73253aa59a17151af7a85a24bace7",
}

# Large enough for the longest corpus line; the 8,192 byte default truncates it.
INPUT_BUFFER_SIZE = 1 << 20

# Indexes into the feature CSV. Known words have 29 fields, unknown words only the first 6.
POS = slice(0, 4)
CTYPE, CFORM, LEMMA, PRON, KANA = 4, 5, 7, 9, 20
KNOWN_FIELDS, UNKNOWN_FIELDS = 29, 6

# Characters that may legitimately be missing from the output (SPACE in char.def, and the
# line feed that separates MeCab input lines).
SKIPPED = set(" \t\n")
SENTENCE_FINAL = "。｡！？!?"

MAX_INPUT_DISPLAY = 200

HEADER = """\
# lucene-gosen golden tokenization output. GENERATED FILE - do not edit by hand.
# Regenerate: python3 gosen-lucene/src/test/scripts/generate-unidic-golden.py --dicdir <unidic-cwj-202512> --write
# dictionary: unidic-cwj-202512
# reference: MeCab 0.996 (this is NOT gosen output; see golden/README.md for the column mapping)
# columns: index, surface, startOffset, endOffset, partOfSpeech, basicForm, conjugationalType, conjugationalForm, readings, pronunciations, cost, sentenceStart
# notation: <null> = null, [a,b] = list, strings escaped with \\t \\n \\r \\\\ \\uXXXX

"""


# --- Corpus and escaping: same rules as GoldenTokenizationTest ---------------------------------

def join_surrogates(s):
    """Combines surrogate pairs into one character, as in a Java string; keeps lone surrogates."""
    return s.encode("utf-16-le", "surrogatepass").decode("utf-16-le", "surrogatepass")


def unescape(s):
    def replace(m):
        e = m.group(1)
        if e[0] == "u" and len(e) == 5:
            return chr(int(e[1:], 16))
        if e in ("t", "n", "r", "\\"):
            return {"t": "\t", "n": "\n", "r": "\r", "\\": "\\"}[e]
        raise ValueError(f"invalid escape in: {s}")
    return join_surrogates(re.sub(r"\\(u[0-9A-Fa-f]{4}|.|$)", replace, s))


def load_corpus():
    corpus = {}
    # read_text() also accepts CRLF. Not str.splitlines(), which splits at U+2028 etc. as well.
    for n, line in enumerate(CORPUS.read_text(encoding="utf-8").split("\n"), 1):
        if not line or line.startswith("#"):
            continue
        case_id, tab, raw = line.partition("\t")
        if not tab or not re.fullmatch(r"[A-Za-z0-9._-]+", case_id) or case_id in corpus:
            raise ValueError(f"{CORPUS}:{n}: invalid or duplicate case")
        parts = re.split(r"\$\{repeat:(\d+):([^}]*)\}", raw)
        text = unescape(parts[0])
        for i in range(1, len(parts), 3):
            text += unescape(parts[i + 1]) * int(parts[i]) + unescape(parts[i + 2])
        corpus[case_id] = join_surrogates(text)
    return corpus


def escape(s):
    out = []
    for c in s:
        if c in "\\\t\n\r":
            out.append({"\\": "\\\\", "\t": "\\t", "\n": "\\n", "\r": "\\r"}[c])
        elif (ord(c) < 0x20 or 0x7F <= ord(c) <= 0x9F or 0xD800 <= ord(c) <= 0xDFFF
              or c in ",[]\u3000\u00a0\u2028\u2029"):
            out.append(f"\\u{ord(c):04X}")
        else:
            out.append(c)
    return "".join(out)


def utf16_length(s):
    """Length in Java chars."""
    return len(s.encode("utf-16-le", "surrogatepass")) // 2


def abbreviate(text):
    """Escapes the input for display, cut to MAX_INPUT_DISPLAY Java chars between characters."""
    shown = escape(text)
    if utf16_length(shown) <= MAX_INPUT_DISPLAY:
        return shown
    shown, length = "", 0
    for c in map(escape, text):  # never cuts a surrogate pair or an escape in half
        length += utf16_length(c)
        if length > MAX_INPUT_DISPLAY:
            break
        shown += c
    return f"{shown}... ({utf16_length(text)} chars)"


# --- MeCab -------------------------------------------------------------------------------------

def run_mecab(mecab, *args, stdin=b""):
    """Returns the standard output; any failure or message on stderr ends the script."""
    try:
        result = subprocess.run([mecab, *args], input=stdin, capture_output=True)
    except OSError as e:
        sys.exit(f"error: cannot run mecab: {e}")
    if result.returncode != 0 or result.stderr:
        message = result.stderr.decode("utf-8", "replace").strip()
        sys.exit(f"error: mecab (exit status {result.returncode}): {message or 'no message'}")
    return result.stdout.decode("utf-8")


def check_environment(mecab, dicdir):
    version = run_mecab(mecab, "--version").strip()
    if version != MECAB_VERSION:
        sys.exit(f"error: expected '{MECAB_VERSION}', found '{version}'")
    for name, expected in DICTIONARY_SHA256.items():
        digest = hashlib.sha256()
        try:
            with open(dicdir / name, "rb") as f:
                while chunk := f.read(1 << 20):
                    digest.update(chunk)
        except OSError as e:
            sys.exit(f"error: cannot read the dictionary (check --dicdir): {e}")
        if digest.hexdigest() != expected:
            sys.exit(f"error: {dicdir / name} is not the unidic-cwj-202512 file")


def analyze(mecab, dicdir, text):
    """Returns (start, end, surface, known, cost, features) tuples; offsets are code points."""
    # -r os.devnull: ignore the user's mecabrc. %ps/%pe are byte offsets within the line and do
    # not include skipped blanks. %H is the raw CSV (%f[n] would print values starting with
    # '*' as an empty string).
    node = "T\t%ps\t%pe\t%s\t%pw\t%H\n".replace("\t", "\\t").replace("\n", "\\n")
    output = run_mecab(
        mecab, "-r", os.devnull, "-d", str(dicdir), "-b", str(INPUT_BUFFER_SIZE),
        "-F", node, "-U", node, "-B", "", "-E", "EOS\\n", stdin=(text + "\n").encode("utf-8"))

    lines = text.split("\n")
    line_no = line_start = 0
    tokens = []
    for row in output.split("\n")[:-1]:
        if line_no == len(lines):
            raise ValueError(f"unexpected mecab output: {row}")
        if row == "EOS":
            line_start += len(lines[line_no]) + 1
            line_no += 1
            continue
        # The status is 0 (known) or 1 (unknown); BOS, EOS and N-best nodes are not expected.
        m = re.fullmatch(r"T\t([0-9]+)\t([0-9]+)\t([01])\t(-?[0-9]+)\t([^\t]+)", row)
        if not m:
            raise ValueError(f"unexpected mecab output: {row}")
        start, end, status, cost, feature = m.groups()
        features = next(csv.reader([feature]))
        known = status == "0"
        if len(features) != (KNOWN_FIELDS if known else UNKNOWN_FIELDS):
            raise ValueError(f"unexpected mecab output: {row}")
        line = lines[line_no].encode("utf-8")
        start, end = (len(line[:int(b)].decode("utf-8")) + line_start for b in (start, end))
        tokens.append((start, end, text[start:end], known, int(cost), features))
    if line_no != len(lines):
        raise ValueError(f"expected {len(lines)} EOS, found {line_no}")

    position = 0
    for start, end in [t[:2] for t in tokens] + [(len(text), len(text))]:
        if start < position or not set(text[position:start]) <= SKIPPED:
            raise ValueError(f"unexpected gap or overlap at {position}: {text[position:start]!r}")
        position = end
    return tokens


# --- Rendering ---------------------------------------------------------------------------------

def reading_list(value):
    return "[]" if value == "*" else f"[{escape(value)}]"


def render_case(case_id, text, tokens):
    out = [f"=== {case_id}", f"input: {abbreviate(text)}", f"finalOffset: {utf16_length(text)}",
           f"tokens: {len(tokens)}"]

    sentence_start = True
    offset = position = 0  # UTF-16 offset of code point 'position'
    for i, (start, end, surface, known, cost, f) in enumerate(tokens):
        offset += utf16_length(text[position:start])
        end_offset = offset + utf16_length(surface)
        final = surface[-1] in SENTENCE_FINAL
        # Repeated marks and blank tokens (CR, U+3000) after a mark still belong to the sentence.
        marked = sentence_start and (i == 0 or not (final or surface.isspace()))
        out.append("\t".join([
            str(i), escape(surface), str(offset), str(end_offset),
            escape("-".join(p for p in f[POS] if p != "*")),
            escape(f[LEMMA]) if known else "*",
            escape(f[CTYPE]), escape(f[CFORM]),
            reading_list(f[KANA]) if known else "[]",
            reading_list(f[PRON]) if known else "[]",
            str(cost), "S" if marked else "-"]))
        sentence_start = final or (sentence_start and not marked)
        offset, position = end_offset, end
    return "\n".join(out) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--dicdir", type=pathlib.Path, required=True,
                        help="directory of the extracted unidic-cwj-202512.zip")
    parser.add_argument("--mecab", default="mecab", help="mecab command (default: mecab)")
    parser.add_argument("--write", action="store_true", help="overwrite the golden file")
    args = parser.parse_args()

    check_environment(args.mecab, args.dicdir)
    actual = HEADER + "\n".join(
        render_case(case_id, text, analyze(args.mecab, args.dicdir, text))
        for case_id, text in load_corpus().items())

    if args.write:
        EXPECTED.parent.mkdir(parents=True, exist_ok=True)
        EXPECTED.write_bytes(actual.encode("utf-8"))
        print(f"wrote {EXPECTED}")
        return
    expected = EXPECTED.read_bytes().decode("utf-8") if EXPECTED.exists() else ""
    if expected != actual:
        sys.stdout.writelines(difflib.unified_diff(
            expected.splitlines(True), actual.splitlines(True), str(EXPECTED), "mecab"))
        sys.exit("error: the golden file differs from the MeCab output")
    print(f"up to date: {EXPECTED}")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError) as e:  # invalid corpus, lone surrogate, unexpected mecab output
        sys.exit(f"error: {e}")
