package app.projectv7.wrapper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Enumeration;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Rewrites the guest libmain.so so PrisonArchitectIAP::IsBundleOwned() and
 * IsChapterOwned(int) return true. The library is located through the ELF
 * dynamic symbol table, so the patch does not depend on version-specific
 * file offsets.
 */
final class PrisonArchitectGuestPatch {
    private PrisonArchitectGuestPatch() {}

    private static final String[] LIBRARIES = {
            "lib/armeabi-v7a/libmain.so",
            "lib/armeabi/libmain.so"
    };
    private static final String BUNDLE_SYMBOL = "_ZN18PrisonArchitectIAP13IsBundleOwnedEv";
    private static final String CHAPTER_SYMBOL = "_ZN18PrisonArchitectIAP14IsChapterOwnedEi";
    private static final byte[] ARM_RETURN_TRUE = {
            0x01, 0x00, (byte) 0xa0, (byte) 0xe3,
            0x1e, (byte) 0xff, 0x2f, (byte) 0xe1
    };

    static void apply(File apk) throws Exception {
        if (apk == null || !apk.isFile()) throw new IOException("Guest APK is missing");
        File temp = File.createTempFile("prisonarchitect-", ".apk", apk.getParentFile());
        try {
            boolean bundlePatched = false;
            try (ZipFile zip = new ZipFile(apk);
                 ZipOutputStream out = new ZipOutputStream(new FileOutputStream(temp))) {
                byte[] buffer = new byte[65536];
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry source = entries.nextElement();
                    String name = source.getName();
                    if (name.startsWith("META-INF/")) continue;

                    byte[] replacement = null;
                    if (isGuestLibrary(name)) {
                        byte[] bytes = readEntry(zip, source);
                        boolean[] result = patchLibrary(bytes);
                        if (result[0] || result[1]) {
                            replacement = bytes;
                            bundlePatched |= result[0];
                        }
                    }

                    ZipEntry dest = new ZipEntry(name);
                    dest.setMethod(source.getMethod());
                    dest.setTime(source.getTime());
                    if (source.getMethod() == ZipEntry.STORED) {
                        if (replacement != null) {
                            CRC32 crc = new CRC32();
                            crc.update(replacement);
                            dest.setSize(replacement.length);
                            dest.setCrc(crc.getValue());
                        } else {
                            dest.setSize(source.getSize());
                            dest.setCrc(source.getCrc());
                        }
                    }
                    out.putNextEntry(dest);
                    if (replacement != null) {
                        out.write(replacement);
                    } else {
                        try (InputStream in = zip.getInputStream(source)) {
                            int read;
                            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
                        }
                    }
                    out.closeEntry();
                }
            }
            if (!bundlePatched) {
                throw new IOException("Prison Architect ownership check was not found in libmain.so");
            }
            java.nio.file.Files.move(temp.toPath(), apk.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally {
            temp.delete();
        }
    }

    private static boolean isGuestLibrary(String name) {
        for (String library : LIBRARIES) if (library.equals(name)) return true;
        return false;
    }

    /** @return {bundlePatched, chapterPatched} */
    private static boolean[] patchLibrary(byte[] elf) throws IOException {
        boolean[] result = new boolean[2];
        int phoff = u32(elf, 28);
        int phentsize = u16(elf, 42);
        int phnum = u16(elf, 44);
        int shoff = u32(elf, 32);
        int shentsize = u16(elf, 46);
        int shnum = u16(elf, 48);
        if (phoff <= 0 || shoff <= 0 || phentsize < 32 || shentsize < 40) {
            throw new IOException("libmain.so is not a 32-bit ELF image");
        }

        int dynsym = -1;
        int dynstr = -1;
        for (int i = 0; i < shnum; i++) {
            int sh = shoff + i * shentsize;
            if (u32(elf, sh + 4) == 11) { // SHT_DYNSYM
                dynsym = sh;
                dynstr = u32(elf, sh + 24); // sh_link
                break;
            }
        }
        if (dynsym < 0 || dynstr < 0 || dynstr >= shnum) {
            throw new IOException("libmain.so has no dynamic symbol table");
        }

        int strOffset = u32(elf, shoff + dynstr * shentsize + 16);
        int strSize = u32(elf, shoff + dynstr * shentsize + 20);
        int symOffset = u32(elf, dynsym + 16);
        int symSize = u32(elf, dynsym + 20);
        int symEntsize = u32(elf, dynsym + 36);
        if (symEntsize <= 0) symEntsize = 16;
        if (strOffset < 0 || strSize < 0 || symOffset < 0 || symSize < 0) {
            throw new IOException("libmain.so has an invalid dynamic symbol table");
        }

        for (int i = 0; i < symSize / symEntsize; i++) {
            int sym = symOffset + i * symEntsize;
            int nameOffset = u32(elf, sym);
            if (nameOffset < 0 || nameOffset >= strSize) continue;
            String name = cstring(elf, strOffset + nameOffset, strOffset + strSize);
            int index;
            if (BUNDLE_SYMBOL.equals(name)) index = 0;
            else if (CHAPTER_SYMBOL.equals(name)) index = 1;
            else continue;

            int value = u32(elf, sym + 4);
            int fileOffset = virtualToFileOffset(elf, phoff, phentsize, phnum, value);
            if (fileOffset < 0 || fileOffset + ARM_RETURN_TRUE.length > elf.length) {
                throw new IOException("Cannot map " + name + " into libmain.so");
            }
            if (!alreadyPatched(elf, fileOffset)) {
                System.arraycopy(ARM_RETURN_TRUE, 0, elf, fileOffset, ARM_RETURN_TRUE.length);
            }
            result[index] = true;
        }
        return result;
    }

    private static boolean alreadyPatched(byte[] elf, int offset) {
        for (int i = 0; i < ARM_RETURN_TRUE.length; i++) {
            if (elf[offset + i] != ARM_RETURN_TRUE[i]) return false;
        }
        return true;
    }

    private static int virtualToFileOffset(byte[] elf, int phoff, int phentsize, int phnum, int value) {
        for (int i = 0; i < phnum; i++) {
            int ph = phoff + i * phentsize;
            if (u32(elf, ph) != 1) continue; // PT_LOAD
            int offset = u32(elf, ph + 4);
            int vaddr = u32(elf, ph + 8);
            int filesz = u32(elf, ph + 16);
            if (value >= vaddr && value < vaddr + filesz) {
                return offset + (value - vaddr);
            }
        }
        return -1;
    }

    private static String cstring(byte[] data, int start, int limit) {
        int end = start;
        while (end < limit && data[end] != 0) end++;
        return new String(data, start, end - start, java.nio.charset.StandardCharsets.US_ASCII);
    }

    private static int u16(byte[] data, int offset) {
        return (data[offset] & 0xff) | ((data[offset + 1] & 0xff) << 8);
    }

    private static int u32(byte[] data, int offset) {
        return (data[offset] & 0xff)
                | ((data[offset + 1] & 0xff) << 8)
                | ((data[offset + 2] & 0xff) << 16)
                | ((data[offset + 3] & 0xff) << 24);
    }

    private static byte[] readEntry(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream in = zip.getInputStream(entry)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(
                    entry.getSize() > 0 ? (int) entry.getSize() : 4096);
            byte[] buffer = new byte[65536];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            return out.toByteArray();
        }
    }
}
