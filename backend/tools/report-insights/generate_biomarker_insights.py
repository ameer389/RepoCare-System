#!/usr/bin/env python3
"""Generate the Report Insights knowledge base JSON from docs/REPORT_INSIGHTS_CONTENT.md.

The content document is the only source of texts. This script copies texts exactly; it never rewords.
It follows the conversion conventions in docs/REPORT_INSIGHTS_V1_DESIGN.md section 9 and
shared/domain/report-insights.md (Content source). Output is deterministic (byte-identical across runs).

Usage (from the repository root):
    python backend/tools/report-insights/generate_biomarker_insights.py
"""

import argparse
import json
import re
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[3]
DEFAULT_CONTENT = REPO_ROOT / "docs" / "REPORT_INSIGHTS_CONTENT.md"
DEFAULT_OUTPUT = REPO_ROOT / "backend" / "src" / "main" / "resources" / "insights" / "biomarker-insights.json"

VERSION = "RC_INSIGHTS_V1"
SOURCE = "MedlinePlus, National Library of Medicine"
REVIEW = "REVIEWED"

# Shared-texts table row label (prefix) -> JSON key, in output order.
SHARED_ROWS = [
    ("Normal", "normal"),
    ("No comparison possible", "noFlag"),
    ("Outside range, no specific text", "noDirectionText"),
    ("fallbackNote", "fallbackNote"),
    ("fallbackNormal", "fallbackNormal"),
    ("fallbackOutside", "fallbackOutside"),
    ("Follow-up", "followUp"),
    ("Source attribution", "sourceAttribution"),
]

# The percentage sentence goes right before this closing doctor sentence in every _PCT low/high text.
DOCTOR_CLOSING = {
    "en": "Your doctor can tell you what it means for you.",
    "ar": "طبيبك يستطيع أن يوضح لك ما تعنيه هذه النتيجة.",
}

# Approved word replacement for "Same texts as X (replace "urea" with "BUN")": English word -> (English, Arabic).
REPLACEMENTS = {("urea", "BUN"): [(r"\burea\b", "BUN"), ("اليوريا", "BUN")]}

HEADING = re.compile(r"^### (?P<codes>[A-Z0-9_]+(?: / [A-Z0-9_]+)?) — .+$")
BLOCK = re.compile(r"^\*\*(?P<fields>About|Low|High|Low / High|About / Low / High)\*\*$")
TEXT = re.compile(r"^- (?P<lang>EN|AR)(?: \((?P<variant>PCT|ABS)\))?: (?P<text>.+)$")
ENDING_MARKER = re.compile(r"\s*\(\+ [^)]*\)$")
NULL_LINE = "- null → shared text."
SAME_DIRECTION = re.compile(r"^- Same (?:text|texts)? ?as (?P<code>[A-Z0-9_]+) (?P<field>low|high)\.$")
SAME_ALL = re.compile(r'^- Same texts as (?P<code>[A-Z0-9_]+) \(replace "(?P<old>[^"]+)" with "(?P<new>[^"]+)"\)\.$')


class ContentError(Exception):
    pass


def fail(line_no, message):
    raise ContentError(f"line {line_no}: {message}")


def parse_shared(lines):
    shared = {}
    start = next(i for i, line in enumerate(lines) if line.startswith("### Shared texts"))
    for i in range(start + 1, len(lines)):
        line = lines[i]
        if line.startswith("---"):
            break
        if not line.startswith("| ") or line.startswith("| Key") or line.startswith("|---"):
            continue
        cells = [cell.strip() for cell in line.strip().strip("|").split(" | ")]
        if len(cells) != 3:
            fail(i + 1, "shared-texts row must have 3 cells")
        label, en, ar = cells
        keys = [key for prefix, key in SHARED_ROWS if label.startswith(prefix)]
        if len(keys) != 1:
            fail(i + 1, f"unknown shared-texts row: {label}")
        if keys[0] in shared:
            fail(i + 1, f"duplicate shared text: {keys[0]}")
        shared[keys[0]] = {"en": en, "ar": ar}
    missing = [key for _, key in SHARED_ROWS if key not in shared]
    if missing:
        raise ContentError(f"missing shared texts: {missing}")
    return {key: shared[key] for _, key in SHARED_ROWS}


def parse_differential(lines):
    start = next(i for i, line in enumerate(lines) if line.startswith("### Differential:"))
    sentence, source = {}, None
    for i in range(start + 1, len(lines)):
        line = lines[i]
        if line.startswith("### "):
            break
        match = TEXT.match(line)
        if match and not match["variant"]:
            sentence[match["lang"].lower()] = match["text"].rstrip()
        if line.startswith("Source for all five: "):
            source = line[len("Source for all five: "):].strip()
    if set(sentence) != {"en", "ar"} or source is None:
        raise ContentError("differential section needs the EN/AR percentage sentence and its source")
    return sentence, source


def source_pages(raw, line_no):
    if raw.startswith(("none", "general")):
        return []
    pages = []
    for item in raw.split(", "):
        item = re.sub(r"\s*\(.*\)$", "", item.strip())
        if not item.startswith("medlineplus.gov/"):
            fail(line_no, f"unexpected source: {item}")
        pages.append(item[len("medlineplus.gov/"):])
    return pages


def parse_sections(lines):
    """Returns raw sections in document order: codes, source, and per-field directives."""
    sections = []
    current = None
    fields = None
    for i, line in enumerate(lines):
        line_no = i + 1
        if line.startswith("#"):
            heading = HEADING.match(line)
            current = None
            fields = None
            if heading:
                current = {"codes": heading["codes"].split(" / "), "line": line_no, "source": None, "fields": {}}
                sections.append(current)
            continue
        if current is None or line.startswith(">") or not line.strip():
            continue
        if line.startswith("Source: "):
            current["source"] = source_pages(line[len("Source: "):].strip(), line_no)
            continue
        block = BLOCK.match(line)
        if block:
            fields = [name.lower() for name in block["fields"].split(" / ")]
            for name in fields:
                if name in current["fields"]:
                    fail(line_no, f"duplicate {name} block")
                current["fields"][name] = []
            continue
        if not line.startswith("- "):
            continue
        if fields is None:
            fail(line_no, "bullet outside an About/Low/High block")
        for name in fields:
            current["fields"][name].append((line_no, line.rstrip()))
    return sections


def resolve_text_bullets(bullets, field, code, line_no):
    """EN/AR bullets -> {"plain": {en, ar}} or per-variant texts for differential about."""
    texts = {}
    for bullet_line, bullet in bullets:
        match = TEXT.match(bullet)
        if not match:
            fail(bullet_line, f"unexpected bullet in {code} {field}: {bullet}")
        key = (match["variant"], match["lang"].lower())
        if key in texts:
            fail(bullet_line, f"duplicate {key} in {code} {field}")
        texts[key] = match["text"].rstrip()
    return texts


def build(content_path):
    lines = content_path.read_text(encoding="utf-8").splitlines()
    shared = parse_shared(lines)
    pct_sentence, differential_source = parse_differential(lines)
    sections = parse_sections(lines)

    # First pass: direct texts and directives per code.
    directives = {}
    order = []
    endings = None
    for section in sections:
        codes = section["codes"]
        is_pair = len(codes) == 2
        if is_pair:
            source = source_pages(differential_source, section["line"])
        elif section["source"] is None:
            fail(section["line"], f"{codes[0]} has no Source line")
        else:
            source = section["source"]
        for name in ("about", "low", "high"):
            if name not in section["fields"]:
                fail(section["line"], f"{codes} has no {name} block")
        for code in codes:
            if code in directives:
                fail(section["line"], f"duplicate code {code}")
            directives[code] = {"pair": codes if is_pair else None, "source": source, "fields": section["fields"],
                                "line": section["line"]}
            order.append(code)
        if codes == ["NEUT_PCT", "NEUT_ABS"]:
            about = resolve_text_bullets(section["fields"]["about"], "about", "NEUT", section["line"])
            endings = {}
            for lang in ("en", "ar"):
                pct, abs_ = about[("PCT", lang)], about[("ABS", lang)]
                base = common_sentence_prefix(pct, abs_)
                endings[("PCT", lang)] = pct[len(base) + 1:]
                endings[("ABS", lang)] = abs_[len(base) + 1:]
    if endings is None:
        raise ContentError("NEUT_PCT / NEUT_ABS section not found (needed for PCT/ABS endings)")

    resolved = {}

    def field_text(code, name, stack=()):
        if (code, name) in resolved:
            return resolved[(code, name)]
        if code in stack:
            raise ContentError(f"copy cycle at {code}")
        info = directives.get(code)
        if info is None:
            raise ContentError(f"reference to unknown code {code}")
        bullets = info["fields"][name]
        if len(bullets) == 1 and bullets[0][1] == NULL_LINE:
            value = None
        elif len(bullets) == 1 and SAME_DIRECTION.match(bullets[0][1]):
            match = SAME_DIRECTION.match(bullets[0][1])
            if match["field"] != name:
                fail(bullets[0][0], f"{code} {name} copies a different direction")
            value = field_text(match["code"], name, stack + (code,))
        elif len(bullets) == 1 and SAME_ALL.match(bullets[0][1]):
            match = SAME_ALL.match(bullets[0][1])
            rules = REPLACEMENTS.get((match["old"], match["new"]))
            if rules is None:
                fail(bullets[0][0], f"no approved replacement for {match['old']} -> {match['new']}")
            copied = field_text(match["code"], name, stack + (code,))
            value = None if copied is None else {
                "en": re.sub(rules[0][0], rules[0][1], copied["en"]),
                "ar": copied["ar"].replace(rules[1][0], rules[1][1]),
            }
        else:
            texts = resolve_text_bullets(bullets, name, code, info["line"])
            if info["pair"]:
                variant = "PCT" if code.endswith("_PCT") else "ABS"
                if name == "about":
                    value = {}
                    for lang in ("en", "ar"):
                        if (variant, lang) in texts:
                            value[lang] = texts[(variant, lang)]
                        elif (None, lang) in texts and ENDING_MARKER.search(texts[(None, lang)]):
                            value[lang] = ENDING_MARKER.sub("", texts[(None, lang)]) + " " + endings[(variant, lang)]
                        else:
                            fail(info["line"], f"{code} about {lang} has no text or ending marker")
                else:
                    value = {lang: texts[(None, lang)] for lang in ("en", "ar")}
            else:
                if set(texts) != {(None, "en"), (None, "ar")}:
                    fail(info["line"], f"{code} {name} needs exactly one EN and one AR text")
                value = {lang: texts[(None, lang)] for lang in ("en", "ar")}
        resolved[(code, name)] = value
        return value

    biomarkers = {}
    for code in order:
        entry = {}
        for name in ("about", "low", "high"):
            value = field_text(code, name)
            if name != "about" and value is not None and directives[code]["pair"] and code.endswith("_PCT"):
                value = {lang: insert_before_closing(value[lang], pct_sentence[lang], code, name, lang)
                         for lang in ("en", "ar")}
            if name == "about" and value is None:
                raise ContentError(f"{code} about cannot be null")
            entry[name] = value
        entry["sourcePages"] = directives[code]["source"]
        entry["review"] = REVIEW
        biomarkers[code] = entry

    return {"version": VERSION, "source": SOURCE, "shared": shared, "biomarkers": biomarkers}


def insert_before_closing(text, sentence, code, field, lang):
    """Puts the percentage sentence right before the closing doctor sentence; fails if there is none."""
    closing = DOCTOR_CLOSING[lang]
    if not text.endswith(" " + closing):
        raise ContentError(f"{code} {field} {lang} does not end with the doctor sentence; cannot place the percentage sentence")
    return text[:-len(closing)] + sentence + " " + closing


def common_sentence_prefix(first, second):
    """Longest common prefix of two texts that ends at a sentence end ('.' followed by a space)."""
    limit = 0
    for i, (a, b) in enumerate(zip(first, second)):
        if a != b:
            break
        if a == "." and i + 1 < len(first) and first[i + 1] == " " and i + 1 < len(second) and second[i + 1] == " ":
            limit = i + 1
    if limit == 0:
        raise ContentError("NEUT PCT/ABS about texts share no common first sentence")
    return first[:limit]


def render(knowledge_base):
    return json.dumps(knowledge_base, ensure_ascii=False, indent=2) + "\n"


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    sys.stderr.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--content", type=Path, default=DEFAULT_CONTENT)
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT)
    args = parser.parse_args()
    try:
        knowledge_base = build(args.content)
    except ContentError as error:
        print(f"Content error: {error}", file=sys.stderr)
        return 1
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_bytes(render(knowledge_base).encode("utf-8"))
    print(f"Wrote {args.output.relative_to(REPO_ROOT) if args.output.is_relative_to(REPO_ROOT) else args.output}: "
          f"version={knowledge_base['version']}, entries={len(knowledge_base['biomarkers'])}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
