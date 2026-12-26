#!/usr/bin/env python3
"""Render the LibreOffice menu labels from translations.properties."""
from pathlib import Path
import argparse
import html
import re

ROOT = Path(__file__).resolve().parents[1]


def read_catalog():
    values = {}
    for line in (ROOT / "translations.properties").read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        key, value = line.split("=", 1)
        values[key.strip()] = value.strip().replace(r"\n", "\n")
    return values


def render():
    template = (ROOT / "Addons.xcu.template").read_text(encoding="utf-8")
    values = read_catalog()

    def replace(match):
        key = match.group(1)
        if key not in values:
            raise SystemExit(f"Missing translation: {key}")
        return html.escape(values[key], quote=False)

    rendered = re.sub(r"@([A-Za-z0-9_.-]+)@", replace, template)
    if re.search(r"@[A-Za-z0-9_.-]+@", rendered):
        raise SystemExit("Unresolved translation placeholder in Addons.xcu.template")
    return rendered.replace(
        "<!-- Generated Addons.xcu. Edit translations.properties and this template, not the generated labels. -->\n",
        "",
    )


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true", help="fail if Addons.xcu is stale")
    args = parser.parse_args()
    output = render()
    target = ROOT / "Addons.xcu"
    if args.check:
        if not target.exists() or target.read_text(encoding="utf-8") != output:
            raise SystemExit("Addons.xcu is stale; run python3 tools/generate_addons.py")
    else:
        target.write_text(output, encoding="utf-8")


if __name__ == "__main__":
    main()
