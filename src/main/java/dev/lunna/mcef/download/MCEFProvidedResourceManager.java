package dev.lunna.mcef.download;

import dev.lunna.mcef.MCEFDownloadManager;
import dev.lunna.mcef.MCEFPlatform;

import java.io.File;

public class MCEFProvidedResourceManager extends MCEFDownloadManager {
    private final File path;

    public MCEFProvidedResourceManager(File path, String[] hosts, String releaseTag, String javaCefCommitHash, MCEFPlatform platform, File directory) {
        super(hosts, releaseTag, javaCefCommitHash, platform, directory);

        this.path = path;
    }

    public MCEFProvidedResourceManager(File path, String[] hosts, String javaCefCommitHash, MCEFPlatform platform, File directory) {
        super(hosts, javaCefCommitHash, platform, directory);

        this.path = path;
    }

    @Override
    public void downloadJcef() {
    }

    @Override
    public boolean requiresDownload() {
        return false;
    }

    @Override
    public File getPlatformDirectory() {
        return this.path;
    }
}
