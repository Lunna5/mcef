/*
 * MCEF (Minecraft Chromium Embedded Framework)
 * Copyright (C) 2025 CCBlueX
 * Copyright (C) 2023 CinemaMod Group
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301
 * USA
 */

package dev.lunna.mcef;

import com.google.gson.JsonParser;
import dev.lunna.mcef.download.MCEFProvidedResourceManager;
import dev.lunna.mcef.listeners.MCEFProgressListener;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.io.FileUtils;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static dev.lunna.mcef.utils.FileUtils.downloadFile;
import static dev.lunna.mcef.utils.FileUtils.extractTarGz;

/**
 * A downloader and extraction tool for java-cef builds.
 * <p>
 * Downloads are provided by <a href="https://github.com/Lunna5/jcefbuild">Lunna5/jcefbuild</a> GitHub releases
 * unless configured otherwise in {@link MCEFSettings}.
 */
public class MCEFDownloadManager {

    public static final String DEFAULT_TAG = "1.0.2";
    public static final String DEFAULT_REPOSITORY = "https://github.com/Lunna5/jcefbuild";

    private static final Map<String, String> KNOWN_TAG_DIGESTS = Map.of(
            "1.0.2/linux-amd64.tar.gz", "caab54d2b4dd8f10cebf5c7910c06f1bae7e637300bddcdca3dd65e47aa3ea58",
            "1.0.2/linux-arm64.tar.gz", "9fe4442287c8bffcb2bc90aff1685dc19cb819161f153f45fdfb995fe48191e6",
            "1.0.2/windows-amd64.tar.gz", "bec37043cc5e42b04ae6046cc2076ee35488c644a84b39918a10c98c4cc4de50",
            "1.0.2/windows-arm64.tar.gz", "c5133d2a4ef95c1bb50cf359d3143cf4e22173171142398b6ff3a64deec919a1"
    );

    private final String[] hosts;
    private final String releaseTag;
    private final @Nullable String javaCefCommitHash;
    private final MCEFPlatform platform;
    public int hostCounter = 0;

    private final File releaseDirectory;
    private final File platformDirectory;

    private final List<MCEFProgressListener> progressListeners = new ArrayList<>();
    private final MCEFProgressListener progressListener = new MCEFProgressListener() {
        @Override
        public void onProgressUpdate(String task, float progress) {
            for (MCEFProgressListener listener : progressListeners) {
                listener.onProgressUpdate(task, progress);
            }
        }

        @Override
        public void onFileStart(String task) {
            for (MCEFProgressListener listener : progressListeners) {
                listener.onFileStart(task);
            }
        }

        @Override
        public void onFileProgress(String task, long bytesRead, long contentLength, boolean done) {
            for (MCEFProgressListener listener : progressListeners) {
                listener.onFileProgress(task, bytesRead, contentLength, done);
            }
        }

        @Override
        public void onFileEnd(String task) {
            for (MCEFProgressListener listener : progressListeners) {
                listener.onFileEnd(task);
            }
        }

        @Override
        public void onComplete() {
            for (MCEFProgressListener listener : progressListeners) {
                listener.onComplete();
            }
        }
    };

    public MCEFDownloadManager(String[] hosts, String releaseTag, @Nullable String javaCefCommitHash, MCEFPlatform platform, File directory) {
        this.hosts = hosts != null && hosts.length > 0 ? hosts : new String[]{DEFAULT_REPOSITORY};
        this.releaseTag = releaseTag != null && !releaseTag.isBlank() ? releaseTag : DEFAULT_TAG;
        this.javaCefCommitHash = javaCefCommitHash;
        this.platform = platform;
        this.releaseDirectory = new File(directory, this.releaseTag);
        this.platformDirectory = new File(this.releaseDirectory, platform.getNormalizedName());
    }

    protected MCEFDownloadManager(String[] hosts, String javaCefCommitHash, MCEFPlatform platform, File directory) {
        this(hosts, MCEF.INSTANCE.getSettings().getReleaseTag(), javaCefCommitHash, platform, directory);
    }

    public File getPlatformDirectory() {
        return platformDirectory;
    }

    public File getCommitDirectory() {
        return releaseDirectory;
    }

    public File getReleaseDirectory() {
        return releaseDirectory;
    }

    public String getReleaseTag() {
        return releaseTag;
    }

    public @Nullable String getJavaCefCommitHash() {
        return javaCefCommitHash;
    }

    public MCEFPlatform getPlatform() {
        return platform;
    }

    static MCEFDownloadManager newResourceManager() throws IOException {
        var javaCefCommit = MCEF.INSTANCE.getJavaCefCommit();
        MCEF.INSTANCE.getLogger().info("JCEF Commit: {}", javaCefCommit);
        var settings = MCEF.INSTANCE.getSettings();

        var providedPath = System.getenv("PROVIDED_JCEF_PATH");

        if (providedPath != null && !providedPath.trim().isEmpty()) {
            return new MCEFProvidedResourceManager(new File(providedPath), settings.getHosts().toArray(new String[0]),
                    settings.getReleaseTag(), javaCefCommit, MCEFPlatform.getPlatform(), settings.getLibrariesDirectory());
        }

        return new MCEFDownloadManager(settings.getHosts().toArray(new String[0]), settings.getReleaseTag(), javaCefCommit,
                MCEFPlatform.getPlatform(), settings.getLibrariesDirectory());
    }

    public boolean isSystemCompatible() {
        return platform.isSystemCompatible();
    }

    public boolean requiresDownload() throws IOException {
        if (!releaseDirectory.exists() && !releaseDirectory.mkdirs()) {
            throw new IOException("Failed to create directory: " + releaseDirectory);
        }

        var checksumFile = new File(releaseDirectory, platform.getArchiveFileName() + ".sha256");

        // If checksum file doesn't exist, we need to download JCEF
        if (!checksumFile.exists()) {
            return true;
        }

        boolean checksumMatches;
        try {
            checksumMatches = compareChecksum(checksumFile);
        } catch (IOException e) {
            MCEF.INSTANCE.getLogger().error("Failed to compare checksum", e);

            // Assume checksum matches if we can't compare
            checksumMatches = true;
        }
        var platformDirectoryValid = hasAllRequiredLibraries();

        MCEF.INSTANCE.getLogger().info("Checksum matches: {}", checksumMatches);
        MCEF.INSTANCE.getLogger().info("Platform directory valid: {}", platformDirectoryValid);

        return !checksumMatches || !platformDirectoryValid;
    }

    public boolean hasAllRequiredLibraries() {
        if (!platformDirectory.exists() || !platformDirectory.isDirectory()) {
            return false;
        }
        for (var lib : platform.requiredLibraries()) {
            if (!new File(platformDirectory, lib).exists()) {
                return false;
            }
        }
        if (platform.isLinux() && !new File(platformDirectory, "jcef_helper").exists()) {
            return false;
        }
        if (platform.isWindows() && !new File(platformDirectory, "jcef_helper.exe").exists()) {
            return false;
        }
        return true;
    }

    public void downloadJcef() throws IOException {
        hostCounter = 0;

        var settings = MCEF.INSTANCE.getSettings();
        var archiveFileName = platform.getArchiveFileName();
        var tarGzArchive = new File(releaseDirectory, archiveFileName);
        var checksumFile = new File(releaseDirectory, archiveFileName + ".sha256");

        String expectedChecksum = getExpectedChecksum();

        while (true) {
            if (tarGzArchive.exists()) {
                try {
                    FileUtils.forceDelete(tarGzArchive);
                } catch (Exception e) {
                    MCEF.INSTANCE.getLogger().warn("Failed to delete existing archive file", e);
                }
            }

            try {
                MCEF.INSTANCE.getLogger().info("Downloading JCEF from {}... [{}/{}]", getJavaCefDownloadUrl(), hostCounter + 1, hosts.length);
                downloadFile(progressListener, "Downloading JCEF", getJavaCefDownloadUrl(), tarGzArchive,
                        settings.getMultiPartDownloadConfig(), settings.getOkHttpClient());

                // Compare checksum of archive file with remote/known checksum
                if (expectedChecksum != null && !expectedChecksum.isBlank()) {
                    progressListener.onProgressUpdate("Comparing Checksum", 0.0f);
                    if (!compareChecksum(expectedChecksum, tarGzArchive)) {
                        throw new IOException("Checksum mismatch for downloaded JCEF archive");
                    }
                    progressListener.onProgressUpdate("Comparing Checksum", 1.0f);
                } else {
                    try (var fis = new FileInputStream(tarGzArchive)) {
                        expectedChecksum = DigestUtils.sha256Hex(fis).trim();
                    }
                }

                try {
                    FileUtils.writeStringToFile(checksumFile, expectedChecksum, StandardCharsets.UTF_8);
                } catch (Exception e) {
                    MCEF.INSTANCE.getLogger().warn("Failed to write checksum file", e);
                }

                break;
            } catch (Exception e) {
                MCEF.INSTANCE.getLogger().error("Failed to download JCEF from host {}", hosts[hostCounter], e);
                hostCounter++;
                if (hostCounter >= hosts.length) {
                    throw new IOException("Failed to download JCEF from all available hosts", e);
                }
            }
        }

        // Delete existing platform directory before extraction
        if (platformDirectory.exists()) {
            MCEF.INSTANCE.getLogger().info("Deleting existing platform directory...");
            FileUtils.deleteQuietly(platformDirectory);
        }

        // Extract JCEF from tar.gz
        try {
            MCEF.INSTANCE.getLogger().info("Extracting JCEF...");
            extractJcefArchive(tarGzArchive);
        } catch (IOException e) {
            throw new IOException("Failed to extract JCEF", e);
        } finally {
            if (tarGzArchive.exists() && !FileUtils.deleteQuietly(tarGzArchive)) {
                try {
                    FileUtils.forceDeleteOnExit(tarGzArchive);
                } catch (Exception ignored) {
                }
            }
        }

        progressListener.onComplete();
    }

    void extractJcefArchive(File tarGzArchive) throws IOException {
        File tempExtractDir = new File(releaseDirectory, "temp_extract_" + System.currentTimeMillis());
        try {
            extractTarGz(progressListener, "Extracting JCEF...", tarGzArchive, tempExtractDir);

            File nativeSourceDir = findNativeDirectory(tempExtractDir);
            if (nativeSourceDir == null) {
                throw new IOException("Failed to locate native binaries in extracted JCEF archive");
            }

            MCEF.INSTANCE.getLogger().info("Found native binaries in: {}", nativeSourceDir.getAbsolutePath());

            if (!platformDirectory.exists() && !platformDirectory.mkdirs()) {
                throw new IOException("Failed to create platform directory: " + platformDirectory.getAbsolutePath());
            }

            FileUtils.copyDirectory(nativeSourceDir, platformDirectory);

            if (platform.isLinux() || platform.isMacOS()) {
                makeBinariesExecutable(platformDirectory);
            }
        } finally {
            FileUtils.deleteQuietly(tempExtractDir);
        }
    }

    private @Nullable File findNativeDirectory(File root) {
        String targetNative = switch (platform) {
            case WINDOWS_AMD64, WINDOWS_ARM64 -> "libcef.dll";
            case LINUX_AMD64, LINUX_ARM64 -> "libcef.so";
            case MACOS_AMD64, MACOS_ARM64 -> "libjcef.dylib";
        };

        // 1. Check bin/lib/linux64, bin/lib/win64, bin/lib/mac64 etc.
        File binLib = new File(root, "bin/lib");
        if (binLib.isDirectory()) {
            File[] subDirs = binLib.listFiles(File::isDirectory);
            if (subDirs != null) {
                for (File subDir : subDirs) {
                    if (containsNative(subDir, targetNative)) {
                        return subDir;
                    }
                }
            }
        }

        // 2. Check platform normalized name (e.g. linux_amd64)
        File platformNamed = new File(root, platform.getNormalizedName());
        if (containsNative(platformNamed, targetNative)) {
            return platformNamed;
        }

        // 3. Root directory itself
        if (containsNative(root, targetNative)) {
            return root;
        }

        // 4. Recursive search fallback
        return searchForDirectoryContaining(root, targetNative);
    }

    private boolean containsNative(File dir, String targetNative) {
        if (!dir.exists() || !dir.isDirectory()) {
            return false;
        }
        if (new File(dir, targetNative).exists()) {
            return true;
        }
        if (targetNative.equals("libjcef.dylib") && new File(dir, "jcef_app.app").exists()) {
            return true;
        }
        return false;
    }

    private @Nullable File searchForDirectoryContaining(File dir, String filename) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.getName().equals(filename)) {
                return dir;
            }
        }
        for (File f : files) {
            if (f.isDirectory()) {
                File found = searchForDirectoryContaining(f, filename);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void makeBinariesExecutable(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (file.isDirectory()) {
                makeBinariesExecutable(file);
            } else {
                String name = file.getName();
                if (name.equals("jcef_helper") || name.equals("chrome-sandbox") || name.endsWith(".so") || name.endsWith(".dylib")) {
                    file.setExecutable(true, false);
                    file.setReadable(true, false);
                }
            }
        }
    }

    public String[] getHosts() {
        return hosts;
    }

    public String getJavaCefDownloadUrl() {
        return getAssetDownloadUrl(platform.getArchiveFileName());
    }

    public String getJavaCefChecksumDownloadUrl() {
        return getAssetDownloadUrl(platform.getArchiveFileName() + ".sha256");
    }

    public String getAssetDownloadUrl(String assetName) {
        String host = hosts[hostCounter].trim();
        while (host.endsWith("/")) {
            host = host.substring(0, host.length() - 1);
        }

        if (host.contains("${tag}") || host.contains("${archive}") || host.contains("${platform}")) {
            return formatURL(host);
        }

        if (host.contains("liquidbounce.net") || host.contains("ccbluex.net")) {
            return host + "/mcef-cef/" + (javaCefCommitHash != null ? javaCefCommitHash : "") + "/" + platform.getNormalizedName();
        }

        if (!host.startsWith("http://") && !host.startsWith("https://")) {
            host = "https://github.com/" + host;
        }

        if (host.contains("/releases/download")) {
            return host + "/" + releaseTag + "/" + assetName;
        } else {
            return host + "/releases/download/" + releaseTag + "/" + assetName;
        }
    }

    private String formatURL(String url) {
        return url
                .replace("${host}", hosts[hostCounter])
                .replace("${tag}", releaseTag)
                .replace("${java-cef-commit}", javaCefCommitHash != null ? javaCefCommitHash : "")
                .replace("${platform}", platform.getNormalizedName())
                .replace("${archive}", platform.getArchiveFileName());
    }

    public @Nullable String getExpectedChecksum() {
        // 1. Try to fetch dynamic checksum from GitHub Release API
        String apiChecksum = fetchChecksumFromGitHub(releaseTag, platform.getArchiveFileName());
        if (apiChecksum != null && !apiChecksum.isBlank()) {
            return apiChecksum;
        }

        // 2. Check predefined known digests
        String known = KNOWN_TAG_DIGESTS.get(releaseTag + "/" + platform.getArchiveFileName());
        if (known != null) {
            return known;
        }

        // 3. Fallback to local checksum file if already saved
        File checksumFile = new File(releaseDirectory, platform.getArchiveFileName() + ".sha256");
        if (checksumFile.exists()) {
            try {
                String local = FileUtils.readFileToString(checksumFile, StandardCharsets.UTF_8).trim();
                if (!local.isEmpty()) {
                    return local;
                }
            } catch (IOException ignored) {
            }
        }

        return null;
    }

    private @Nullable String fetchChecksumFromGitHub(String tag, String archiveFileName) {
        String repo = getGitHubRepository();
        if (repo == null) {
            return null;
        }

        String apiUrl = "https://api.github.com/repos/" + repo + "/releases/tags/" + tag;
        var settings = MCEF.INSTANCE.getSettings();
        var client = settings.getOkHttpClient();
        if (client == null) {
            client = new OkHttpClient();
        }

        var request = new Request.Builder()
                .url(apiUrl)
                .header("User-Agent", "MCEF")
                .header("Accept", "application/vnd.github+json")
                .build();

        try (var response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                MCEF.INSTANCE.getLogger().warn("GitHub API returned HTTP {} when querying release tag {}", response.code(), tag);
                return null;
            }

            var body = response.body();
            if (body == null) {
                return null;
            }

            var jsonObject = JsonParser.parseString(body.string()).getAsJsonObject();
            if (jsonObject.has("assets")) {
                var assets = jsonObject.getAsJsonArray("assets");
                for (var element : assets) {
                    var assetObj = element.getAsJsonObject();
                    if (assetObj.has("name") && assetObj.get("name").getAsString().equals(archiveFileName)) {
                        if (assetObj.has("digest") && !assetObj.get("digest").isJsonNull()) {
                            String digest = assetObj.get("digest").getAsString();
                            if (digest.startsWith("sha256:")) {
                                return digest.substring("sha256:".length());
                            }
                            return digest;
                        }
                    }
                }
            }
        } catch (Exception e) {
            MCEF.INSTANCE.getLogger().warn("Failed to fetch release metadata from GitHub API", e);
        }

        return null;
    }

    private @Nullable String getGitHubRepository() {
        String host = hosts[hostCounter].trim();
        while (host.endsWith("/")) {
            host = host.substring(0, host.length() - 1);
        }
        if (host.startsWith("https://github.com/")) {
            String repo = host.substring("https://github.com/".length());
            int idx = repo.indexOf("/releases");
            return idx != -1 ? repo.substring(0, idx) : repo;
        } else if (host.startsWith("http://github.com/")) {
            String repo = host.substring("http://github.com/".length());
            int idx = repo.indexOf("/releases");
            return idx != -1 ? repo.substring(0, idx) : repo;
        } else if (!host.contains("://")) {
            return host;
        }
        return "Lunna5/jcefbuild";
    }

    private boolean compareChecksum(File checksumFile) throws IOException {
        String expectedChecksum = getExpectedChecksum();
        if (expectedChecksum == null) {
            return checksumFile.exists();
        }

        if (checksumFile.exists()) {
            String localChecksum = FileUtils.readFileToString(checksumFile, StandardCharsets.UTF_8).trim();
            if (expectedChecksum.equalsIgnoreCase(localChecksum)) {
                return true;
            }
            FileUtils.deleteQuietly(checksumFile);
        }

        return false;
    }

    private boolean compareChecksum(String expectedChecksum, File archiveFile) {
        progressListener.onProgressUpdate("Comparing Checksum", 0.0f);

        if (!archiveFile.exists()) {
            throw new RuntimeException("Archive file does not exist");
        }

        try (var fis = new FileInputStream(archiveFile)) {
            var actualChecksum = DigestUtils.sha256Hex(fis).trim();

            progressListener.onProgressUpdate("Comparing Checksum", 1.0f);
            return expectedChecksum.equalsIgnoreCase(actualChecksum);
        } catch (IOException e) {
            throw new RuntimeException("Error reading archive file for checksum calculation", e);
        }
    }

    private boolean compareChecksum(File checksumFile, File archiveFile) {
        if (!checksumFile.exists()) {
            throw new RuntimeException("Checksum file does not exist");
        }

        try {
            var checksum = FileUtils.readFileToString(checksumFile, StandardCharsets.UTF_8).trim();
            return compareChecksum(checksum, archiveFile);
        } catch (IOException e) {
            throw new RuntimeException("Error reading checksum file", e);
        }
    }

    public void registerProgressListener(MCEFProgressListener listener) {
        if (listener != null && !progressListeners.contains(listener)) {
            progressListeners.add(listener);
        }
    }

    public void unregisterProgressListener(MCEFProgressListener listener) {
        progressListeners.remove(listener);
    }

}
