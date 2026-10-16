#!/usr/bin/env python3
"""Verify the Report Insights knowledge base JSON against docs/REPORT_INSIGHTS_CONTENT.md.

Independent of the generator: it locates each code's section by searching the document, rebuilds every
expected text from the document lines, and compares it with the JSON. It checks:

1. every JSON text equals a document line, or a documented derivation rebuilt here;
2. every EN/AR text line and shared-texts cell in the document is used at least once;
3. the 61 entries, the null directions, sourcePages, version, source, and REVIEWED status.

It prints every derived (non-verbatim) text for human review. Exit code 0 means verified.

Usage (from the repository root):
    python backend/tools/report-insights/verify_biomarker_insights.py
"""

import argparse
import json
import re
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[3]
DEFAULT_CONTENT = REPO_ROOT / "docs" / "REPORT_INSIGHTS_CONTENT.md"
DEFAULT_JSON = REPO_ROOT / "backend" / "src" / "main" / "resources" / "insights" / "biomarker-insights.json"

EXPECTED_SHARED_KEYS = ["normal", "noFlag", "noDirectionText", "fallbackNote", "fallbackNormal",
                        "fallbackOutside", "followUp", "sourceAttribution"]
SHARED_LABELS = {"Normal": "normal", "No comparison possible": "noFlag",
                 "Outside range, no specific text": "noDirectionText", "fallbackNote": "fallbackNote",
                 "fallbackNormal": "fallbackNormal", "fallbackOutside": "fallbackOutside",
                 "Follow-up": "followUp", "Source attribution": "sourceAttribution"}
LANGS = ("en", "ar")
LANG_TAG = {"en": "EN", "ar": "AR"}
DOCTOR_CLOSING = {"en": "Your doctor can tell you what it means for you.",
                  "ar": "طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة."}


class Doc:
    def __init__(self, path):
        self.lines = path.read_text(encoding="utf-8").splitlines()
        self.used = set()

    def text_lines(self):
        return [i for i, line in enumerate(self.lines) if re.match(r"^- (EN|AR)( \((PCT|ABS)\))?: ", line)]

    def value(self, index):
        self.used.add(index)
        return self.lines[index].split(": ", 1)[1].rstrip()

    def section(self, code):
        pattern = re.compile(r"^### (.+?) — ")
        hits = [i for i, line in enumerate(self.lines)
                if pattern.match(line) and code in pattern.match(line).group(1).split(" / ")]
        if len(hits) != 1:
            raise AssertionError(f"{code}: expected exactly one section heading, found {len(hits)}")
        start = hits[0]
        end = next((i for i in range(start + 1, len(self.lines)) if self.lines[i].startswith("#")), len(self.lines))
        return start, end

    def block(self, code, field):
        start, end = self.section(code)
        header = None
        for i in range(start, end):
            match = re.match(r"^\*\*(.+)\*\*$", self.lines[i])
            if match and field.capitalize() in [part.strip() for part in match.group(1).split("/")]:
                header = i
        if header is None:
            raise AssertionError(f"{code}: no block for {field}")
        bullets = []
        for i in range(header + 1, end):
            line = self.lines[i]
            if line.startswith("**"):
                break
            if line.startswith("- "):
                bullets.append(i)
        return bullets

    def find_line(self, prefix, start=0):
        return next(i for i in range(start, len(self.lines)) if self.lines[i].startswith(prefix))


def neut_endings(doc):
    bullets = doc.block("NEUT_PCT", "about")
    texts = {}
    for i in bullets:
        tag, text = doc.lines[i].split(": ", 1)
        texts[tag] = text.rstrip()
    endings = {}
    for lang in LANGS:
        pct, abs_ = texts[f"- {LANG_TAG[lang]} (PCT)"], texts[f"- {LANG_TAG[lang]} (ABS)"]
        sentences_pct, sentences_abs = pct.split(". "), abs_.split(". ")
        shared = 0
        while sentences_pct[shared] == sentences_abs[shared]:
            shared += 1
        endings[("PCT", lang)] = ". ".join(sentences_pct[shared:])
        endings[("ABS", lang)] = ". ".join(sentences_abs[shared:])
    return endings


def percentage_sentence(doc):
    start = doc.find_line("### Differential:")
    sentence = {}
    for lang in LANGS:
        index = doc.find_line(f"- {LANG_TAG[lang]}: ", start)
        sentence[lang] = doc.value(index)
    return sentence


def expected_direction(doc, code, field, lang, depth=0):
    """Returns (text or None, label) for a low/high/about field from the code's own section."""
    if depth > 3:
        raise AssertionError(f"{code}: copy chain too deep")
    bullets = doc.block(code, field)
    lines = [doc.lines[i] for i in bullets]
    if lines == ["- null → shared text."]:
        doc.used.add(bullets[0])
        return None, "null"
    if len(lines) == 1:
        copy = re.match(r"^- Same (?:texts? )?as ([A-Z0-9_]+)(?: (low|high))?(?: \(replace \"(\w+)\" with \"(\w+)\"\))?\.$",
                        lines[0])
        if copy:
            source_code, source_field, old, new = copy.groups()
            text, _ = expected_direction(doc, source_code, source_field or field, lang, depth + 1)
            if text is None:
                return None, f"null (copied from {source_code})"
            if old is None:
                return text, f"copy of {source_code} {source_field or field}"
            assert (old, new) == ("urea", "BUN"), f"{code}: unapproved replacement {old}->{new}"
            replaced = text.replace("urea", "BUN") if lang == "en" else text.replace("اليوريا", "BUN")
            if replaced == text:
                return text, f"copy of {source_code} {field} (no \"urea\" to replace)"
            return replaced, f"{source_code} {field} with urea→BUN"
    pair = code.endswith(("_PCT", "_ABS"))
    variant = code.rsplit("_", 1)[1] if pair else None
    tags = {doc.lines[i].split(": ", 1)[0]: i for i in bullets}
    if pair and field == "about":
        tag = f"- {LANG_TAG[lang]} ({variant})"
        if tag in tags:
            return doc.value(tags[tag]), "verbatim"
        base = re.sub(r"\s*\(\+ [^)]*\)$", "", doc.value(tags[f"- {LANG_TAG[lang]}"]))
        return base + " " + neut_endings(doc)[(variant, lang)], f"about + NEUT {variant} ending"
    tag = f"- {LANG_TAG[lang]}"
    assert tag in tags, f"{code} {field}: no {tag} line"
    return doc.value(tags[tag]), "verbatim"


def source_pages(doc, code):
    start, end = doc.section(code)
    line = next((doc.lines[i] for i in range(start, end) if doc.lines[i].startswith("Source:")), None)
    if line is None:
        differential = doc.find_line("Source for all five: ")
        line = doc.lines[differential]
    return [page.rstrip(",") for page in re.findall(r"medlineplus\.gov/(\S+)", line)]


def shared_texts(doc):
    result = {}
    for line in doc.lines:
        if not line.startswith("| "):
            continue
        cells = [cell.strip() for cell in line.strip("|").split("|")]
        for label, key in SHARED_LABELS.items():
            if cells[0].startswith(label) and len(cells) == 3:
                result[key] = {"en": cells[1], "ar": cells[2]}
    return result


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    sys.stderr.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--content", type=Path, default=DEFAULT_CONTENT)
    parser.add_argument("--json", type=Path, default=DEFAULT_JSON)
    args = parser.parse_args()

    doc = Doc(args.content)
    kb = json.loads(args.json.read_text(encoding="utf-8"))
    errors, derived, copies = [], [], []

    def check(condition, message):
        if not condition:
            errors.append(message)

    check(kb.get("version") == "RC_INSIGHTS_V1", "version must be RC_INSIGHTS_V1")
    check(kb.get("source") == "MedlinePlus, National Library of Medicine", "unexpected source")
    check(list(kb.get("shared", {})) == EXPECTED_SHARED_KEYS, f"shared keys: {list(kb.get('shared', {}))}")
    doc_shared = shared_texts(doc)
    check(doc_shared == {key: kb["shared"].get(key) for key in doc_shared} and len(doc_shared) == 8,
          "shared texts differ from the content document table")

    doc_codes = []
    for line in doc.lines:
        match = re.match(r"^### ([A-Z0-9_]+(?: / [A-Z0-9_]+)?) — ", line)
        if match:
            doc_codes.extend(match.group(1).split(" / "))
    check(list(kb["biomarkers"]) == doc_codes, "biomarker codes or their order differ from the document")
    check(len(doc_codes) == 61, f"expected 61 codes, found {len(doc_codes)}")

    pct = percentage_sentence(doc)
    nulls = []
    for code, entry in kb["biomarkers"].items():
        check(list(entry) == ["about", "low", "high", "sourcePages", "review"], f"{code}: unexpected keys")
        check(entry.get("review") == "REVIEWED", f"{code}: review must be REVIEWED")
        check(entry.get("sourcePages") == source_pages(doc, code), f"{code}: sourcePages differ")
        for field in ("about", "low", "high"):
            actual = entry[field]
            expected = {}
            labels = set()
            for lang in LANGS:
                text, label = expected_direction(doc, code, field, lang)
                if text is not None and field != "about" and code.endswith("_PCT"):
                    closing = DOCTOR_CLOSING[lang]
                    check(text.endswith(closing), f"{code} {field} {lang}: no closing doctor sentence")
                    body = text[:-len(closing)].rstrip()
                    text = f"{body} {pct[lang]} {closing}"
                    label = label + " with percentage sentence before the doctor line"
                expected[lang] = text
                labels.add(label)
            if expected["en"] is None or expected["ar"] is None:
                check(expected["en"] is None and expected["ar"] is None, f"{code} {field}: half null")
                check(actual is None, f"{code} {field}: expected null")
                nulls.append(f"{code}.{field}")
                continue
            check(actual == expected, f"{code} {field}: text differs from the document")
            for label in sorted(labels):
                if label.startswith("copy of"):
                    copies.append(f"{code}.{field}: {label}")
                elif label != "verbatim":
                    for lang in LANGS:
                        derived.append((f"{code}.{field}.{lang}", label, expected[lang]))

    unused = [i + 1 for i in doc.text_lines() if i not in doc.used]
    check(not unused, f"document text lines never used: {unused}")

    print(f"Derived texts ({len(derived)}), rebuilt from document lines:")
    for name, label, text in derived:
        print(f"\n[{name}] {label}\n  {text}")
    print(f"\nVerbatim copies ({len(copies)}):")
    for line in copies:
        print(f"  {line}")
    print(f"\nNull directions ({len(nulls)}): {', '.join(nulls)}")
    print(f"\nEntries: {len(kb['biomarkers'])}; document text lines used: {len(doc.used & set(doc.text_lines()))}"
          f"/{len(doc.text_lines())}")
    if errors:
        print(f"\nFAILED ({len(errors)}):")
        for error in errors:
            print(f"  - {error}")
        return 1
    print("\nVERIFIED: the JSON matches the content document.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
