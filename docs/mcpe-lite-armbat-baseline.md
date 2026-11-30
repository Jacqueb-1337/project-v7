# Minecraft PE Lite: Armbat baseline (experimental)

Tested 2026-11-30 on OnePlus CPH2611, Android 16 ARM64, using Armbat 0.1.5. This is a standalone Armbat test, not a PV7-generated APK.

## Input

- Package: `com.mojang.minecraftpe.demo`
- APK reported as 0.2.1 (version code 2016 by archive listing)
- APK SHA-256: `7a81988fb151e1f457367a6ea17ef55ed6ff64770409d2682714724b25411711`
- Native library: `lib/armeabi-v7a/libminecraftpe.so`, 4,131,656 bytes
- Guest activity: `com.mojang.minecraftpe.Minecraft_Market_Demo`

## Observations

- Portrait virtual display: guest requests landscape, host activity is destroyed during startup (DEX/native/resources stages). No gameplay.
- Landscape virtual display (2780x1264 logical resolution), restarted host: guest executes, initializes graphics, uploads textures, calls OpenGL ES 1.x fixed-function APIs and reaches `eglSwapBuffers`.
- Repeated `glDrawArrays got unmapped guest range 0x00000000+...` warnings (96, 480, 672, 864, 960, 1920 bytes among observed ranges). Captured host image remains black.
- Swap count increased to 1260 after roughly 24 seconds (~52 swaps/s, not verified rendered FPS). Guest reported 27 live threads. Test stopped to avoid unnecessary device load.

## Next investigation

Audit Armbat GLES1 client-array/VBO binding and draw forwarding. In particular, determine whether zero-valued pointers are valid buffer offsets or incorrectly forwarded guest pointers; inspect enabled client arrays and associated buffer binding state before changing semantics. Confirm actual guest surface capture independently of host display. Fix and test on an isolated build before adapting into PV7 standalone packaging. No gameplay compatibility claim yet.

No game APK or proprietary game assets are committed. Keep PV7 Unity and Cocos2d backends unchanged.
