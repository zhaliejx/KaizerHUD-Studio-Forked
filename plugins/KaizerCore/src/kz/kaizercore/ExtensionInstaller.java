package kz.kaizercore;

import org.bukkit.plugin.Plugin;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Installs KaizerExtension beside Geyser when KaizerCore is first enabled.
 * The extension is loaded by Geyser on its next startup, so the server must restart
 * after the first download.
 */
final class ExtensionInstaller {
    private static final String EXTENSION_FILE = "KaizerExtension-1.0.3.jar";
    private static final String DOWNLOAD_URL =
            "https://github.com/tomzangsad/KaizerHUD-Studio/releases/download/v1.2.0/" + EXTENSION_FILE;
    private static final int MAX_DOWNLOAD_BYTES = 20 * 1024 * 1024;

    private ExtensionInstaller() {}

    static void start(KaizerCorePlugin core) {
        Plugin geyser = core.getServer().getPluginManager().getPlugin("Geyser-Spigot");
        if (geyser == null || !geyser.isEnabled()) {
            core.getLogger().fine("Geyser-Spigot not detected; skipping automatic KaizerExtension installation.");
            return;
        }

        Path extensionDir = geyser.getDataFolder().toPath().resolve("extensions");
        Path target = extensionDir.resolve(EXTENSION_FILE);

        core.getServer().getScheduler().runTaskAsynchronously(core, () -> {
            if (Files.isRegularFile(target) && fileLooksValid(target)) {
                core.getLogger().info("KaizerExtension is already installed in " + extensionDir + ".");
                return;
            }

            Path temp = extensionDir.resolve(EXTENSION_FILE + ".download");
            HttpURLConnection connection = null;
            try {
                Files.createDirectories(extensionDir);
                connection = (HttpURLConnection) new URL(DOWNLOAD_URL).openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(10_000);
                connection.setReadTimeout(30_000);
                connection.setInstanceFollowRedirects(true);
                connection.setRequestProperty("User-Agent", "KaizerCore-ExtensionInstaller");
                int status = connection.getResponseCode();
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new IllegalStateException("GitHub returned HTTP " + status);
                }

                long length = connection.getContentLengthLong();
                if (length > MAX_DOWNLOAD_BYTES) {
                    throw new IllegalStateException("Extension download exceeds the 20 MiB safety limit.");
                }

                long total = 0;
                try (InputStream in = new BufferedInputStream(connection.getInputStream());
                     var out = new BufferedOutputStream(Files.newOutputStream(temp))) {
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        total += read;
                        if (total > MAX_DOWNLOAD_BYTES) {
                            throw new IllegalStateException("Extension download exceeds the 20 MiB safety limit.");
                        }
                        out.write(buffer, 0, read);
                    }
                }

                if (total < 4 || !fileLooksValid(temp)) {
                    throw new IllegalStateException("Downloaded file is not a valid JAR archive.");
                }

                try {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ignored) {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                }
                core.getLogger().info("Downloaded " + EXTENSION_FILE + " to " + extensionDir
                        + ". Restart the server to let Geyser load the extension.");
            } catch (Exception ex) {
                core.getLogger().warning("Could not automatically install KaizerExtension: " + ex.getMessage());
                core.getLogger().warning("Download it manually from " + DOWNLOAD_URL
                        + " and place it in " + extensionDir + ".");
                try { Files.deleteIfExists(temp); } catch (Exception ignored) {}
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private static boolean fileLooksValid(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            return in.read() == 'P' && in.read() == 'K' && in.read() == 3 && in.read() == 4;
        } catch (Exception ignored) {
            return false;
        }
    }
}
