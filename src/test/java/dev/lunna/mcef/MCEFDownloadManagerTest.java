package dev.lunna.mcef;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class MCEFDownloadManagerTest {

    @TempDir
    private Path tempDirectory;

    @Test
    void defaultSettingsUseGithubAndTag102() {
        var settings = new MCEFSettings();
        assertEquals("1.0.2", settings.getReleaseTag());
        assertEquals(1, settings.getHosts().size());
        assertEquals("https://github.com/Lunna5/jcefbuild", settings.getHosts().get(0));
    }

    @Test
    void platformArchiveNamesMatchAssets() {
        assertEquals("linux-amd64.tar.gz", MCEFPlatform.LINUX_AMD64.getArchiveFileName());
        assertEquals("linux-arm64.tar.gz", MCEFPlatform.LINUX_ARM64.getArchiveFileName());
        assertEquals("windows-amd64.tar.gz", MCEFPlatform.WINDOWS_AMD64.getArchiveFileName());
        assertEquals("windows-arm64.tar.gz", MCEFPlatform.WINDOWS_ARM64.getArchiveFileName());
        assertEquals("macosx-amd64.tar.gz", MCEFPlatform.MACOS_AMD64.getArchiveFileName());
        assertEquals("macosx-arm64.tar.gz", MCEFPlatform.MACOS_ARM64.getArchiveFileName());
    }

    @Test
    void downloadUrlConstructedCorrectly() {
        var downloadManager = new MCEFDownloadManager(
                new String[]{"https://github.com/Lunna5/jcefbuild"},
                "1.0.2",
                "b853a9d87fd0a7553001ce0785fee73d55be8d64",
                MCEFPlatform.LINUX_AMD64,
                tempDirectory.toFile()
        );

        assertEquals("https://github.com/Lunna5/jcefbuild/releases/download/1.0.2/linux-amd64.tar.gz",
                downloadManager.getJavaCefDownloadUrl());
        assertEquals("https://github.com/Lunna5/jcefbuild/releases/download/1.0.2/linux-amd64.tar.gz.sha256",
                downloadManager.getJavaCefChecksumDownloadUrl());
    }

    @Test
    void downloadUrlHandlesRepoNameWithoutScheme() {
        var downloadManager = new MCEFDownloadManager(
                new String[]{"Lunna5/jcefbuild"},
                "1.0.2",
                null,
                MCEFPlatform.WINDOWS_AMD64,
                tempDirectory.toFile()
        );

        assertEquals("https://github.com/Lunna5/jcefbuild/releases/download/1.0.2/windows-amd64.tar.gz",
                downloadManager.getJavaCefDownloadUrl());
    }

    @Test
    void downloadUrlHandlesTrailingSlash() {
        var downloadManager = new MCEFDownloadManager(
                new String[]{"https://github.com/Lunna5/jcefbuild/"},
                "1.0.2",
                null,
                MCEFPlatform.LINUX_ARM64,
                tempDirectory.toFile()
        );

        assertEquals("https://github.com/Lunna5/jcefbuild/releases/download/1.0.2/linux-arm64.tar.gz",
                downloadManager.getJavaCefDownloadUrl());
    }

    @Test
    void downloadUrlHandlesCustomTag() {
        var downloadManager = new MCEFDownloadManager(
                new String[]{"https://github.com/Lunna5/jcefbuild"},
                "2.0.0",
                null,
                MCEFPlatform.WINDOWS_ARM64,
                tempDirectory.toFile()
        );

        assertEquals("https://github.com/Lunna5/jcefbuild/releases/download/2.0.0/windows-arm64.tar.gz",
                downloadManager.getJavaCefDownloadUrl());
    }

    @Test
    void expectedChecksumResolvedForKnownTag102() {
        var linuxAmd64 = new MCEFDownloadManager(
                new String[]{"https://github.com/Lunna5/jcefbuild"},
                "1.0.2",
                null,
                MCEFPlatform.LINUX_AMD64,
                tempDirectory.toFile()
        );
        assertEquals("caab54d2b4dd8f10cebf5c7910c06f1bae7e637300bddcdca3dd65e47aa3ea58", linuxAmd64.getExpectedChecksum());

        var linuxArm64 = new MCEFDownloadManager(
                new String[]{"https://github.com/Lunna5/jcefbuild"},
                "1.0.2",
                null,
                MCEFPlatform.LINUX_ARM64,
                tempDirectory.toFile()
        );
        assertEquals("9fe4442287c8bffcb2bc90aff1685dc19cb819161f153f45fdfb995fe48191e6", linuxArm64.getExpectedChecksum());

        var winAmd64 = new MCEFDownloadManager(
                new String[]{"https://github.com/Lunna5/jcefbuild"},
                "1.0.2",
                null,
                MCEFPlatform.WINDOWS_AMD64,
                tempDirectory.toFile()
        );
        assertEquals("bec37043cc5e42b04ae6046cc2076ee35488c644a84b39918a10c98c4cc4de50", winAmd64.getExpectedChecksum());

        var winArm64 = new MCEFDownloadManager(
                new String[]{"https://github.com/Lunna5/jcefbuild"},
                "1.0.2",
                null,
                MCEFPlatform.WINDOWS_ARM64,
                tempDirectory.toFile()
        );
        assertEquals("c5133d2a4ef95c1bb50cf359d3143cf4e22173171142398b6ff3a64deec919a1", winArm64.getExpectedChecksum());
    }

    @Test
    void requiresDownloadReturnsTrueWhenChecksumFileMissing() throws IOException {
        var downloadManager = new MCEFDownloadManager(
                new String[]{"https://github.com/Lunna5/jcefbuild"},
                "1.0.2",
                null,
                MCEFPlatform.LINUX_AMD64,
                tempDirectory.toFile()
        );

        assertTrue(downloadManager.requiresDownload());
    }

    @Test
    void requiresDownloadReturnsFalseWhenChecksumAndLibrariesMatch() throws IOException {
        var downloadManager = new MCEFDownloadManager(
                new String[]{"https://github.com/Lunna5/jcefbuild"},
                "1.0.2",
                null,
                MCEFPlatform.LINUX_AMD64,
                tempDirectory.toFile()
        );

        // Create checksum file with matching checksum
        var checksumFile = new File(downloadManager.getReleaseDirectory(), "linux-amd64.tar.gz.sha256");
        FileUtils.writeStringToFile(checksumFile, "caab54d2b4dd8f10cebf5c7910c06f1bae7e637300bddcdca3dd65e47aa3ea58", StandardCharsets.UTF_8);

        // Create required libraries
        var platformDir = downloadManager.getPlatformDirectory();
        platformDir.mkdirs();
        new File(platformDir, "libcef.so").createNewFile();
        new File(platformDir, "libjcef.so").createNewFile();
        new File(platformDir, "jcef_helper").createNewFile();

        assertFalse(downloadManager.requiresDownload());
    }

    @Test
    void requiresDownloadReturnsTrueWhenRequiredLibraryMissing() throws IOException {
        var downloadManager = new MCEFDownloadManager(
                new String[]{"https://github.com/Lunna5/jcefbuild"},
                "1.0.2",
                null,
                MCEFPlatform.LINUX_AMD64,
                tempDirectory.toFile()
        );

        var checksumFile = new File(downloadManager.getReleaseDirectory(), "linux-amd64.tar.gz.sha256");
        FileUtils.writeStringToFile(checksumFile, "caab54d2b4dd8f10cebf5c7910c06f1bae7e637300bddcdca3dd65e47aa3ea58", StandardCharsets.UTF_8);

        var platformDir = downloadManager.getPlatformDirectory();
        platformDir.mkdirs();
        new File(platformDir, "libcef.so").createNewFile();
        // Missing libjcef.so and jcef_helper

        assertTrue(downloadManager.requiresDownload());
    }

    @Test
    void extractJcefArchiveExtractsBinLibIntoPlatformDirectory() throws IOException {
        var downloadManager = new MCEFDownloadManager(
                new String[]{"https://github.com/Lunna5/jcefbuild"},
                "1.0.2",
                null,
                MCEFPlatform.LINUX_AMD64,
                tempDirectory.toFile()
        );

        // Create a mock tar.gz archive structured like Lunna5/jcefbuild (with bin/lib/linux64)
        File tarGzFile = new File(downloadManager.getReleaseDirectory(), "linux-amd64.tar.gz");
        tarGzFile.getParentFile().mkdirs();

        try (var fos = new FileOutputStream(tarGzFile);
             var gzos = new GzipCompressorOutputStream(fos);
             var tarOs = new TarArchiveOutputStream(gzos)) {

            // Add bin/lib/linux64/libcef.so
            byte[] libcefBytes = "libcef content".getBytes(StandardCharsets.UTF_8);
            TarArchiveEntry cefEntry = new TarArchiveEntry("bin/lib/linux64/libcef.so");
            cefEntry.setSize(libcefBytes.length);
            tarOs.putArchiveEntry(cefEntry);
            tarOs.write(libcefBytes);
            tarOs.closeArchiveEntry();

            // Add bin/lib/linux64/libjcef.so
            byte[] libjcefBytes = "libjcef content".getBytes(StandardCharsets.UTF_8);
            TarArchiveEntry jcefEntry = new TarArchiveEntry("bin/lib/linux64/libjcef.so");
            jcefEntry.setSize(libjcefBytes.length);
            tarOs.putArchiveEntry(jcefEntry);
            tarOs.write(libjcefBytes);
            tarOs.closeArchiveEntry();

            // Add bin/lib/linux64/jcef_helper
            byte[] helperBytes = "jcef_helper binary".getBytes(StandardCharsets.UTF_8);
            TarArchiveEntry helperEntry = new TarArchiveEntry("bin/lib/linux64/jcef_helper");
            helperEntry.setSize(helperBytes.length);
            tarOs.putArchiveEntry(helperEntry);
            tarOs.write(helperBytes);
            tarOs.closeArchiveEntry();

            // Add bin/lib/linux64/locales/en-US.pak
            byte[] pakBytes = "locales content".getBytes(StandardCharsets.UTF_8);
            TarArchiveEntry pakEntry = new TarArchiveEntry("bin/lib/linux64/locales/en-US.pak");
            pakEntry.setSize(pakBytes.length);
            tarOs.putArchiveEntry(pakEntry);
            tarOs.write(pakBytes);
            tarOs.closeArchiveEntry();

            // Add docs/index.html (should not end up in platformDirectory)
            byte[] docBytes = "docs content".getBytes(StandardCharsets.UTF_8);
            TarArchiveEntry docEntry = new TarArchiveEntry("docs/index.html");
            docEntry.setSize(docBytes.length);
            tarOs.putArchiveEntry(docEntry);
            tarOs.write(docBytes);
            tarOs.closeArchiveEntry();
        }

        downloadManager.extractJcefArchive(tarGzFile);

        var platformDir = downloadManager.getPlatformDirectory();
        assertTrue(new File(platformDir, "libcef.so").exists());
        assertTrue(new File(platformDir, "libjcef.so").exists());
        assertTrue(new File(platformDir, "jcef_helper").exists());
        assertTrue(new File(platformDir, "locales/en-US.pak").exists());
        assertFalse(new File(platformDir, "docs/index.html").exists());
        assertTrue(downloadManager.hasAllRequiredLibraries());
    }
}
