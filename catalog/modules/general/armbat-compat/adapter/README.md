# PV7 ARMbat adapter

The catalog wires the input adapter through the wrapper's generic
`pv7.backend.inputAdapterClass` property. The adapter routes UI touches to
regular Android guest activities and leaves native activities on ARMbat's
native input path. It uses ARMbat frame internals, so verify this contract
when upgrading the runtime.

Build the adapter with `bash adapter/build.sh` from the module directory.
Confirm the bundled runtime with `sha256sum -c adapter/runtime.sha256`.

The pinned runtime binaries came from the working `armbat-mcpe-vbo.apk`
test build. The VBO fix is present in those binaries. Its source diff still
needs recovery before it can be reapplied automatically to a new upstream
ARMbat revision.
