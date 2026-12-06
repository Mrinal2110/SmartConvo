#!/usr/bin/env bash
# Fetches the on-device MiniLM files into models/minilm/ (git-ignored). Build-time only:
# the app bundles them as assets and never downloads anything at runtime.
#
#   scripts/fetch-minilm.sh              model + vocabulary (for the APK and engine tests)
#   scripts/fetch-minilm.sh --reference  also tokenizer.json and the fp32 model, for reference checks
#
# Files are pinned to a Hugging Face commit and verified against scripts/minilm.sha256.
set -euo pipefail
cd "$(dirname "$0")/.."

REPO="sentence-transformers/all-MiniLM-L6-v2"
REV="$(grep -E '^revision ' scripts/minilm.sha256 | awk '{print $2}')"
DEST="models/minilm"
mkdir -p "$DEST"

files=("onnx/model_qint8_arm64.onnx:model.onnx" "vocab.txt:vocab.txt")
if [[ "${1:-}" == "--reference" ]]; then
  files+=("tokenizer.json:tokenizer.json" "onnx/model.onnx:model-fp32.onnx")
fi

for f in "${files[@]}"; do
  src="${f%%:*}"; out="$DEST/${f##*:}"
  want="$(grep -E " ${f##*:}\$" scripts/minilm.sha256 | awk '{print $1}' || true)"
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
  echo "ok $out ($got)"
done
echo "$REV" > "$DEST/REVISION"
