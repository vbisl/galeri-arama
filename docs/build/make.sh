#!/usr/bin/env bash
# Raporu yeniden üretir: src.md + refs.py -> ../rapor.docx ve ../rapor.pdf
# Gerekenler: pandoc, python-docx, LibreOffice (soffice + python3-uno)
set -e
cd "$(dirname "$0")"
REPO="$(cd ../.. && pwd)"
python3 build.py "$REPO"
python3 tables.py _out/rapor_raw.docx _out/rapor_tw.docx
python3 upd.py "$PWD/_out/rapor_tw.docx" "$REPO/docs/rapor.docx" "$REPO/docs/rapor.pdf"
cp _out/rapor_body.md "$REPO/docs/rapor.md"
