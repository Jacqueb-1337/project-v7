#!/usr/bin/env bash
# Run in a disposable ARMbat build checkout before compiling the native runtime.
set -euo pipefail
if [[ $# != 1 ]]; then
    echo "Usage: bash prepare-graphics.sh ARMbat-build-checkout" >&2
    exit 2
fi
adapter=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
patch="$adapter/patches/0001-record-gles-buffer-bindings.patch"
checkout=$1
upstream_fix=2edff0ccf5460a1bb1af243bb939eb8c6bded485
path=runtime/src/hle/guest_gles.cpp

git -C "$checkout" rev-parse --verify HEAD >/dev/null
if git -C "$checkout" apply --reverse --check "$patch" 2>/dev/null; then
    echo "PV7 graphics patch is already applied"
elif git -C "$checkout" diff --quiet "$upstream_fix" HEAD -- "$path" 2>/dev/null ||
     git -C "$checkout" merge-base --is-ancestor "$upstream_fix" HEAD 2>/dev/null; then
    # Check the current working source too, so a later revert cannot pass.
    python3 - "$checkout/$path" <<'PY'
import re
import sys
from pathlib import Path

source = Path(sys.argv[1]).read_text()
for entry, field, pointer_arg in (
    ("glVertexPointer", "vertex", 3),
    ("glColorPointer", "color", 3),
    ("glTexCoordPointer", "texcoord", 3),
    ("glNormalPointer", "normal", 2),
):
    prefix = 'registry.Add("' + entry + '"'
    if prefix not in source:
        raise SystemExit(f"Review ARMbat graphics changes: missing {entry}")
    body = source.split(prefix, 1)[1].split("registry.Add(", 1)[0]
    pattern = (r"if\s*\(!ok\)\s*\{\s*return;\s*\}\s*\{\s*"
               r"const std::lock_guard lock\(state->mutex\);\s*"
               rf"state->legacy_{field}\.pointer = call\.Arg\({pointer_arg}\);\s*"
               rf"state->legacy_{field}\.buffer = buffer;")
    body = re.sub(r"//[^\n]*", "", body)
    if not re.search(pattern, body):
        raise SystemExit(f"Review ARMbat graphics changes: {entry} no longer records VBO state as expected")
PY
    echo "ARMbat includes the upstream graphics fix"
else
    git -C "$checkout" apply --check "$patch"
    git -C "$checkout" apply "$patch"
    echo "Applied PV7 graphics patch"
fi
