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

## Guest native library stubs

`patches/0002-recover-guest-library-stubs.patch` adds a general fallback
for Java `System.loadLibrary` requests when a guest's generated stub is
missing from code cache. The fallback checks the selected ARM32 ABI in
the guest APK and recreates the wrapper's stub in private persistent
storage. It does not copy ARM32 libraries into the Android host loader.

Apply this patch in the disposable ARMbat build checkout before building
its Android classes. Replace the matching module DEX files together
after verifying guests can start and call their native libraries.

## ARMbat 0.3.7 runtime

The released runtime was built from ARMbat revision
`cd8aa37bfc243ec54274f57b70b1607cfedc0193` with
`patches/0003-armbat-runtime-integration.patch`. Apply that snapshot to
a clean checkout on its own. It contains the runtime changes used for the
PV7 guest launcher, storage fallback, Supervisor fault reporting, and GLES
array validation in this build.

## GLES1 draw compatibility

Apply `patches/0004-remove-unsafe-draw-diagnostics.patch` after 0003.
It removes the diagnostic framebuffer-state query from indexed draws,
which otherwise called a GLES2-only entry point on GLES1 contexts.
The GLES2 shader-input validation remains unchanged.

## Private storage for PV7 wrappers

Apply patch 0005 after the runtime integration patches. Generated PV7 apps
use their own GuestSharedStorage/files/armbat directory for guest files and
saves and the existing private GuestSharedStorage/obb folder for expansion
files. Standalone ARMbat still uses its shared library. No existing save
directories are moved or deleted.

Patch 0006 makes embedded ARMbat use the host display by default and
reads the registered Supervisor size override before boot. Standalone
ARMbat keeps its existing display preferences.

## Embedded pending intents and expansion storage

Patch 0007 initializes the pending-intent bridge from the embedded host
activity and creates private OBB aliases for both Android path spellings.
Only GuestPendingIntents and GuestStorage are replaced in classes2.dex;
the native runtime and other payloads remain pinned.

## Shared OBB recovery (0.3.12)

Apply patch 0008 after 0007. Java and native OBB probes report through the shared supervisor. The ARM64 JNI runtime and DEX are updated together. Device testing pending.

## Directory-based OBB detection (0.3.13)

Apply patch 0009 after 0008. Java list/listFiles and native readdir/getdents64 report an empty mapped expansion directory using the reserved .pv7-directory.obb marker. Requires core 1.1.1 for importing without an exact filename.

## Guest toast window attribution

Apply patch 0010 after the existing runtime patches. Android's ToastPresenter
uses the context package in the actual toast window attributes, so a guest
package distinct from the installed wrapper can cause a SecurityException.
The patch attributes only direct framework toast package queries to the actual
host package and preserves normal guest identity, resources, and storage.
It does not change external service binding or billing policy.

Run the GuestToastAttributionTest unit tests and test real guest text and
custom toasts with different host/guest package IDs on Android 16. Also check
that ordinary guest identity, resources, dialogs, and storage remain intact.
Rebuild and verify the runtime DEX payload and update its hashes and module
version together before releasing. The source patch alone is not a new module
binary.

The 0.3.14 candidate uses a method-only DEX transplant from the compiled
GuestContext.getPackageName implementation and the new GuestToastAttribution
class. MergeToast.java (dexlib2 3.0.3 and Guava 32.0.1-android) verifies the
expected class inventory and rejects synthetic dependencies in the getter.
Compile patch 0010 against the existing ARMbat integration checkout, then D8
the two Kotlin classes and run MergeToast with the 0.3.13 classes2.dex,
the D8 patch dex, and an output dex. Do not use this on a different baseline
without inspecting the method and its dependencies. Kotlin compile, eight
compiled-helper cases and catalog validation passed. Android device testing
is still required before release.

## Optional real Play billing (0.3.15)

Apply patch 0011 after 0010. Compile release Kotlin, D8 GuestContext and GuestPlayBilling, then use MergeBilling.java with the verified 0.3.14 baseline DEX. Only the legacy bindService method and new helper are changed. BillingCheck.java covers the eligibility gate with 12 cases. The optional module marker enables the connection only for the original matching installed identity and the genuine system Play Store billing endpoint, with normal platform permissions and unmodified responses. No entitlement bypass or purchase emulation. Device verification remains pending.

## Runtime OBB mapping and secondary DEX initialization (0.3.17)

Apply patch 0013 after 0012. Embedded launchers initialize the existing DEX staging runtime using the host application context. Guest File allocations map runtime-composed paths for the active guest OBB directory; other packages are not redirected. The rewrite cache version is 10. This is a compatibility shim, not a security sandbox. Existing Android permissions and read-only DEX staging are retained.

Release Kotlin/Java compilation, benign ZIP regression, and on-device ART fixture passed (nested File construction, OBB write, secondary DEX loading, read-only staging and byte equality). Full guest launcher/game testing remains outstanding. Runtime DEX class inventory is 7715, adding only GuestFile and GuestObbPath. Dependency DEX, native libraries, host template and billing module remain unchanged.

0.3.18: Resolve legacy guest native-library paths, use natural display orientation, and provide N64oid's opt-in ROM chooser root. Java-hosted controller events are forwarded by core-compat 1.1.4. NativeActivity input routing is unchanged.

## Unity 5.1 graphics compatibility (0.3.19)

Apply patches 0015, 0016 and 0017 in order after 0014. Found with SPACECOM
(Unity 5.1.2f1), which aborted at startup on 0.3.18 and now reaches gameplay.

- **0015** adds `glGetProgramInterfaceiv`, `glGetProgramResourceiv` and
  `glGetProgramResourceName`. The unimplemented fallback left Unity's
  out-parameter untouched, so it sized an allocation from a stack word
  (~2.9 GB) and aborted.
- **0016** refuses `eglCreateContext` requests above ES 3.0 with
  `EGL_BAD_MATCH`, reported through the next `eglGetError` on that thread.
  The container answers 3.0 to every version query; granting the 3.1 context
  Unity asks for first made Unity record a 3.1 device, then reject its own GPU
  ("OpenGL ES 3.1 is required ... only supports OpenGL 3.0") and `exit(1)`.
  An engine that only accepts 3.1+ now fails at context creation instead of
  running against a mismatched surface.
- **0017** adds the ES 3.0 uniform block queries `glGetUniformBlockIndex`,
  `glGetActiveUniformBlockiv`, `glGetActiveUniformBlockName` and
  `glGetActiveUniformsiv`, which Unity uses for in-game shaders.

Every new query zeroes its outputs before asking the driver, so a driver error,
missing entry point or handle 0 yields "nothing" rather than stale memory.

Built with NDK r28c (28.2.13676358, the same clang build as 0.3.18) from
revision `cd8aa37b` with 0003-0017. Only `libarmbat_jni.so` changes; the DEX
payloads and `libguestsdk.so` are unchanged. Verified on a Pixel 8 (Android
17): menu, touch input and a skirmish match. Other ARMbat games not retested.
