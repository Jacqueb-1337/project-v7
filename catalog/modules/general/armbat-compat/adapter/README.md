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

## Guest permission identity (0.3.19)

Patch 0015 maps archive self-permission checks to the actual host package and restricts the legacy storage fallback to storage permissions. MergePermission.java replaces only checkPermission in the pinned classes2.dex. The wrapper assembler declares optional org.apache.http.legacy for ARMbat. Device regression testing pending.

## Guest runtime permission interception (0.3.19 candidate)

Patch 0016 extends the DEX rewrite to Activity requests, archive-wide
inheritance and statically recognized reflective Activity permission lookups.
Unknown reflection and JNI callers are not rewritten. Cache revision 12.
Compile the patched GuestDex Kotlin source with compatible Kotlin 2.2
metadata and GuestPermissions Java source, D8 both into a patch DEX, then
use MergeGuestPermissions.java with the verified 0.3.19 identity-fix
baseline. It checks the GuestDex public ABI, removed internal references
and the complete class inventory. Native libraries and platform/dependency
DEX are unchanged. Update runtime.sha256 and validate the catalog.

The permission-tests fixtures exercise direct, inherited, cross-DEX,
reflective, unrelated and register-range call sites on the JVM with
dexlib2 3.0.3, Kotlin stdlib, compiled runtime classes and Android SDK.
Compile PermissionFixture with the SDK and D8 it. Compile Parent and
Child together but D8 each separately. Verify and VerifyMulti inspect
the rewritten fixtures; VerifyRange checks register preservation. The
ArmbatLog and Environment stubs are test-only, not runtime inputs.
Device consent/callback tests remain required.

## Optional Play Games resolution and native input (0.3.21)
Patch 0018 guards the exact Extreme Driving 4.12 original DEX SHA-256 and
GooglePlayServicesUtil.getErrorDialog missing-services status (1).
The nonmodal dialog cancels instead of opening a recovery window.
Service availability, authentication, purchases and other errors are unchanged.
Cache revision 14. VerifyGms checks the actual original DEX guard and
original branch. The module input adapter now routes native activities
through GuestNatives.touch using the mapped MotionEvent; existing host
gesture cancellation applies. Device verification remains pending.

## SPACECOM graphics compatibility (0.3.22)

Dane Powell contributed PR #50, based on 0.3.18, reporting SPACECOM 1.0.21
menu, audio, and skirmish gameplay on Pixel 8. Apply graphics patches
0019-0021 after 0018; 0019 adds ES 3.1 program queries, 0020 rejects
contexts above the advertised ES 3.0, and 0021 backports the final
reviewed ARMbat PR #305 uniform block queries (driver error semantics,
guest-range checks, bounded uniformCount). Existing permission, input,
DEX and storage changes remain in place. Rebuild the native runtime from
the pinned revision with NDK r28c; retest existing ARMbat games. The
rebased runtime has not yet been gameplay tested.

## Legacy soft-keyboard focus (0.3.23)

Backports upstream ARMbat PRs #398 (shlesh) and #474 (pes2019futcr7).
Archives targeting Android 8.1 and earlier get legacy first-view and
zero-size focus behavior. The helper restores previous values at endWorld;
missing or inaccessible framework fields are tolerated. Modern targets
are unaffected.

For source rebuilds apply patch 0022 after 0021 and copy Pv7LegacyFocus.java
to app/src/main/java/dev/armbat/. For the pinned 0.3.22 DEX, compile the
helper with javac --release 8, D8 --min-api 24, and run MergeLegacyFocus.java
with smali-dexlib2 3.0.3 and Guava 32.0.1-android. Arguments: original DEX,
helper DEX, output DEX. Exactly two launcher hooks and one helper are added.
Run the JVM fixtures in focus-tests. Catalog and CNR checks passed.
PV7 device keyboard behavior and hidden-API availability remain unverified.

## Compressed ETC1 texture extension (0.3.24)

Apply patch 0023 after 0022. The filtered GLES extension list omitted
`GL_OES_compressed_ETC1_RGB8_texture` even on drivers that report it, so
Let's Go to Mars! 1.1.0 (issue #51) skipped its compressed textures and
rendered white surfaces and a white character silhouette. The entry is
advertised only when the native driver already reports it; compressed
uploads were already forwarded to the driver. Rebuild the native runtime
from the pinned revision with NDK r28c, BIONIC=ON, static STL, ARM64
API 31 RelWithDebInfo. Only `runtime/src/hle/guest_gles.cpp` differs from
0.3.23; all DEX and other payloads are unchanged.

The 0.3.24 `libarmbat_jni.so` is 8,039,752 bytes with SHA-256
`ccd6e349799c81f00829931b0765b71426e1ad686a3f65d74bff0a23c8236712`.
On the OnePlus 12R test device (CPH2611), the candidate restored the
title screen and the 3D welcome scene showed textured Sciaparelli and
environment, where the unfixed 0.3.23 runtime showed a white silhouette
and surfaces. The candidate was tested only as a temporary bind mount
over an existing installation; the shipped DEX payload and package were
not rebuilt. Minecraft PE Demo 0.2.1 was also retested by patching it on
the same device with this catalog: the menu rendered and Creative mode
generated and rendered a world. The `minecraft-demo-remote-lan` module
embeds a full ARMbat runtime copy, so 0.1.1 rebuilds that library from
the 0.3.24 source plus its `remote-lan.patch` (8,040,088 bytes,
SHA-256 `2512d93a66cf991b5f1cb1951ffbe1907fe1425c8f540a93f89e27a0ecf14ed6`),
replacing the pre-modular 0.1.0 library that lacked current JNI entry
points. Because the module overrides armbat-compat's native payload, it
must be rebuilt whenever ARMbat changes. Re-patching Minecraft PE Demo
0.2.1 with 0.1.1 rendered the menu and a Creative world without any
temporary mount. No other ARMbat games have been retested yet.

## Fixed range instruction rewriting (0.3.25)

Apply patch 0024 after 0023. `GuestDex` passed `registerCount` and
`startRegister` to `ImmutableInstruction3rc` in swapped order; that
constructor takes `startRegister` first. Range-form constructor and call
rewrites therefore turned, for example, `invoke-direct/range {v24 .. v25}`
into a call starting at `v2`, which ART rejected while creating the guest
Activity. Fix both rewrite paths and bump `CACHE_VERSION` from 14 to 15 so
existing cached rewritten DEX files are rebuilt. Rebuild `classes2.dex`
from the 0.3.24 runtime with that fix (8,829,140 bytes, SHA-256
`ad91128d43b77f0b9c2de872a4abbf5a94a71e102121a4a3da521bec7a51d62a`);
native libraries, other DEX payloads and platform files are unchanged.
Verified on the OnePlus 12R: full Minecraft Pocket Edition 1.1.5.1
passed Activity creation and reached its main menu instead of failing
with the ART verifier error and supervisor startup failure.
