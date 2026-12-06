#!/usr/bin/env bash
# Fetches one candidate rephraser model into models/rephraser/<name>/ (git-ignored), for the
# evaluation on CI and for building the optional rephraser pack. Never bundled in the APK.
#
#   scripts/fetch-rephraser.sh smollm2-135m-int8 | smollm2-360m-int8 | qwen2.5-0.5b-int8
#
# Files are pinned to a Hugging Face commit and checked against scripts/rephraser.sha256.
# A name without a pinned revision resolves "main" once and prints the values to pin.
set -euo pipefail
cd "$(dirname "$0")/.."

NAME="${1:?model name}"
case "$NAME" in
  smollm2-135m-int8) REPO="HuggingFaceTB/SmolLM2-135M-Instruct";  MODEL="onnx/model_int8.onnx" ;;
  smollm2-360m-int8) REPO="HuggingFaceTB/SmolLM2-360M-Instruct";  MODEL="onnx/model_int8.onnx" ;;
  qwen2.5-0.5b-int8) REPO="onnx-community/Qwen2.5-0.5B-Instruct"; MODEL="onnx/model_int8.onnx" ;;
  *) echo "unknown model $NAME"; exit 2 ;;
esac
PINS=scripts/rephraser.sha256
REV="$(awk -v n="$NAME" '$1=="revision" && $2==n {print $3}' "$PINS")"
if [[ -z "$REV" ]]; then
  REV="$(curl -fsSL "https://huggingface.co/api/models/$REPO" | python3 -c 'import json,sys; print(json.load(sys.stdin)["sha"])')"
  echo "::warning::No pinned revision for $NAME; using main = $REV. Pin it: revision $NAME $REV"
fi
DEST="models/rephraser/$NAME"
mkdir -p "$DEST"

for f in "$MODEL:model.onnx" "vocab.json:vocab.json" "merges.txt:merges.txt" "tokenizer.json:tokenizer.json"; do
  src="${f%%:*}"; out="$DEST/${f##*:}"; key="$NAME/${f##*:}"
  want="$(awk -v k="$key" '$2==k {print $1}' "$PINS")"
  if [[ -f "$out" && -n "$want" ]] && echo "$want  $out" | sha256sum -c --status; then
    echo "ok (cached) $out"; continue
  fi
  curl -fsSL --retry 4 --retry-delay 3 -o "$out.part" "https://huggingface.co/$REPO/resolve/$REV/$src"
  mv "$out.part" "$out"
  got="$(sha256sum "$out" | awk '{print $1}')"
  if [[ -z "$want" ]]; then
    echo "::warning::No pinned checksum for $key; got $got"
  elif [[ "$got" != "$want" ]]; then
    echo "::error::Checksum mismatch for $out: expected $want, got $got"; rm -f "$out"; exit 1
  fi
  echo "ok $out ($got) $(stat -c %s "$out") bytes"
done
echo "$REV" > "$DEST/REVISION"
