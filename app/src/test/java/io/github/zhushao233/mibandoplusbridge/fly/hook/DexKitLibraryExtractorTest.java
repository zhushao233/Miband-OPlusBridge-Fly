// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public final class DexKitLibraryExtractorTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void extractsMatchingAbiAndReplacesDamagedCache() throws Exception {
        byte[] library = "dexkit-native-test".getBytes(StandardCharsets.UTF_8);
        File moduleApk = moduleApk("lib/arm64-v8a/libdexkit.so", library);
        File root = temporary.newFolder("libs");
        File staleVersion = new File(root, "v100/old.so");
        assertTrue(staleVersion.getParentFile().mkdirs());
        Files.write(staleVersion.toPath(), new byte[] {1});

        DexKitLibraryExtractor.Extraction first = DexKitLibraryExtractor.extract(
                moduleApk, root, 147,
                new String[] {"x86_64", "arm64-v8a"});
        assertArrayEquals(library, Files.readAllBytes(first.file().toPath()));
        org.junit.Assert.assertEquals("arm64-v8a", first.abi());
        assertFalse(staleVersion.exists());

        Files.write(first.file().toPath(), new byte[] {0});
        File temporaryPart = new File(first.file().getParentFile(), "libdexkit-left.tmp");
        Files.write(temporaryPart.toPath(), new byte[] {0});
        DexKitLibraryExtractor.Extraction repaired = DexKitLibraryExtractor.extract(
                moduleApk, root, 147, new String[] {"arm64-v8a"});
        assertArrayEquals(library, Files.readAllBytes(repaired.file().toPath()));
        assertFalse(temporaryPart.exists());
    }

    @Test public void missingAbiLeavesNoLibrary() throws Exception {
        File moduleApk = moduleApk("lib/x86/libdexkit.so", new byte[] {1, 2});
        File root = temporary.newFolder("missing");
        try {
            DexKitLibraryExtractor.extract(moduleApk, root, 147,
                    new String[] {"arm64-v8a"});
            fail("missing ABI must throw");
        } catch (IOException expected) {
            org.junit.Assert.assertEquals("abi-missing", expected.getMessage());
        }
        assertFalse(new File(root, "v147/arm64-v8a/libdexkit.so").exists());
    }

    @Test public void corruptApkDoesNotPublishPartialFile() throws Exception {
        File corrupt = temporary.newFile("corrupt.apk");
        Files.write(corrupt.toPath(), new byte[] {1, 2, 3, 4});
        File root = temporary.newFolder("corrupt");
        try {
            DexKitLibraryExtractor.extract(corrupt, root, 147,
                    new String[] {"arm64-v8a"});
            fail("corrupt APK must throw");
        } catch (IOException expected) {
            // Zip parsing reports the damaged archive before a target can be installed.
        }
        File directory = new File(root, "v147/arm64-v8a");
        File[] leftovers = directory.listFiles((ignored, name) -> name.endsWith(".tmp"));
        assertTrue(leftovers == null || leftovers.length == 0);
    }

    private File moduleApk(String entryName, byte[] bytes) throws IOException {
        File apk = temporary.newFile("module-" + System.nanoTime() + ".apk");
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(apk))) {
            zip.putNextEntry(new ZipEntry(entryName));
            zip.write(bytes);
            zip.closeEntry();
        }
        return apk;
    }
}
