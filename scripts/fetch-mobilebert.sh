#!/usr/bin/env bash
# Fetches the MobileBERT answer reader into models/mobilebert/ (git-ignored). Build-time only:
# the app bundles it as assets and never downloads anything at runtime.
#
#   scripts/fetch-mobilebert.sh              int8 model + vocabulary (APK and engine tests)
#   scripts/fetch-mobilebert.sh --reference  also tokenizer.json, for the reference check
#
# Model: csarron/mobilebert-uncased-squad-v2 (MIT), ONNX export by onnx-community.
# Files are pinned to a Hugging Face commit and verified against scripts/mobilebert.sha256.
set -euo pipefail
cd "$(dirname "$0")/.."

REPO="onnx-community/mobilebert-uncased-squad-v2-ONNX"
REV="$(grep -E '^revision ' scripts/mobilebert.sha256 | awk '{print $2}')"
DEST="models/mobilebert"
mkdir -p "$DEST"

files=("onnx/model_int8.onnx:model.onnx" "vocab.txt:vocab.txt")
if [[ "${1:-}" == "--reference" ]]; then
  files+=("tokenizer.json:tokenizer.json")
fi

for f in "${files[@]}"; do
  src="${f%%:*}"; out="$DEST/${f##*:}"
  want="$(grep -E " ${f##*:}\$" scripts/mobilebert.sha256 | awk '{print $1}' || true)"
  if [[ -f "$out" && -n "$want" ]] && echo "$want  $out" | sha256sum -c --status; then
    echo "ok (cached) $out"; continue
  fi
  curl -fsSL --retry 4 --retry-delay 3 -o "$out.part" "https://huggingface.co/$REPO/resolve/$REV/$src"
  mv "$out.part" "$out"
  got="$(sha256sum "$out" | awk '{print $1}')"
  if [[ -z "$want" ]]; then
    echo "::warning::No pinned checksum for ${f##*:}; got $got"
  elif [[ "$got" != "$want" ]]; then
    echo "::error::Checksum mismatch for $out: expected $want, got $got"; rm -f "$out"; exit 1
  fi
  echo "ok $out ($got) $(stat -c %s "$out") bytes"
done
echo "$REV" > "$DEST/REVISION"
