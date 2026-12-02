# PV7 ARMbat adapter

The catalog wires the input adapter through the wrapper's generic
`pv7.backend.inputAdapterClass` property. The adapter routes UI touches to
regular Android guest activities and leaves native activities on ARMbat's
native input path. It uses ARMbat frame internals, so verify this contract
when upgrading the runtime.

Build the adapter with `bash adapter/build.sh` from the module directory.
Confirm the bundled runtime with `sha256sum -c adapter/runtime.sha256`.

## Graphics fix

The pinned runtime binaries came from the working `armbat-mcpe-vbo.apk`
test build. Its original GLES source patch is stored under `patches/`.
It records the bound vertex buffer for each fixed-function array,
including when the pointer is an offset into a nonzero buffer.

After checking out a pinned ARMbat revision in a disposable build
worktree, run `bash adapter/prepare-graphics.sh /path/to/armbat-worktree`
from this module directory before building ARMbat. The original test
baseline was ARMbat v0.1.5 (`cd8aa37bfc243ec54274f57b70b1607cfedc0193`).
Upstream commit `2edff0ccf5460a1bb1af243bb939eb8c6bded485` already
includes the same fix. The script checks for it and stops if the
expected code has changed and needs review.

After building a new runtime, update the module payloads and their
hashes together, bump the module version, then verify the Minecraft
menu and world before publishing the replacement binaries.
