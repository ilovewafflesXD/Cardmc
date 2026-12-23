package dev.cardmc.compat;

import dev.cardmc.api.PluginContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static dev.cardmc.compat.CompatibilityInventory.Ecosystem.*;
import static dev.cardmc.compat.CompatibilityInventory.Location.MODS;
import static dev.cardmc.compat.CompatibilityInventory.Location.PLUGINS;
import static dev.cardmc.compat.CompatibilityInventory.Status.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompatibilityInventoryTest {
    @TempDir
    Path directory;

    @Test
    void identifiesPluginAndModMarkersWithoutReadingTheirContents() throws IOException {
        Path plugins = Files.createDirectory(directory.resolve("plugins"));
        Path mods = Files.createDirectory(directory.resolve("mods"));
        jar(plugins.resolve("legacy.jar"), "plugin.yml");
        jar(plugins.resolve("paper.JAR"), "paper-plugin.yml", "plugin.yml");
        jar(mods.resolve("fabric.jar"), "fabric.mod.json");
        jar(mods.resolve("forge.jar"), "META-INF/mods.toml");
        jar(mods.resolve("legacy-forge.jar"), "mcmod.info");
        jar(mods.resolve("neoforge.jar"), "META-INF/neoforge.mods.toml");
        jar(mods.resolve("quilt.jar"), "quilt.mod.json");

        var entries = CompatibilityInventory.scan(plugins, mods);

        assertEquals(List.of(
                List.of(BUKKIT),
                List.of(PAPER, BUKKIT),
                List.of(FABRIC),
                List.of(FORGE),
                List.of(LEGACY_FORGE),
                List.of(NEOFORGE),
                List.of(QUILT)), entries.stream().map(CompatibilityInventory.Entry::ecosystems).toList());
        assertTrue(entries.stream().allMatch(entry -> entry.status() == UNSUPPORTED));
        assertEquals(PLUGINS, entries.get(1).location());
        assertEquals(MODS, entries.get(2).location());
        assertTrue(entries.get(3).message().contains("Forge or legacy NeoForge"));
    }

    @Test
    void separatesNativeCandidatesFromMisplacedPlugins() throws IOException {
        Path plugins = Files.createDirectory(directory.resolve("plugins"));
        Path mods = Files.createDirectory(directory.resolve("mods"));
        jar(plugins.resolve("mixed.jar"), "plugin.yml", PluginContext.DESCRIPTOR_PATH);
        jar(plugins.resolve("native.jar"), PluginContext.DESCRIPTOR_PATH);
        jar(mods.resolve("native.jar"), PluginContext.DESCRIPTOR_PATH);

        var entries = CompatibilityInventory.scan(plugins, mods);

        assertEquals(List.of(NATIVE_CANDIDATE, NATIVE_CANDIDATE, MISPLACED),
                entries.stream().map(CompatibilityInventory.Entry::status).toList());
        assertEquals(List.of(CARDMC, BUKKIT), entries.getFirst().ecosystems());
        assertTrue(entries.getLast().message().contains("plugins/"));
    }

    @Test
    void reportsUnreadableOrUnknownJarsAndIgnoresNestedPathsAndNonJars() throws IOException {
        Path plugins = Files.createDirectory(directory.resolve("plugins"));
        Path archiveDirectory = Files.createDirectory(plugins.resolve("archives"));
        Files.writeString(plugins.resolve("broken.jar"), "not a JAR");
        jar(plugins.resolve("library.jar"), "nested/plugin.yml", "plugin.yml/", "com/example/Invalid.class");
        jar(archiveDirectory.resolve("old.jar"), "plugin.yml");
        jar(plugins.resolve("archive.zip"), "plugin.yml");

        var entries = CompatibilityInventory.scan(plugins, directory.resolve("missing"));

        assertEquals(List.of(UNREADABLE, UNRECOGNIZED),
                entries.stream().map(CompatibilityInventory.Entry::status).toList());
        assertTrue(entries.stream().allMatch(entry -> entry.ecosystems().isEmpty()));
    }

    @Test
    void doesNotFollowSymbolicLinks() throws IOException {
        Path plugins = Files.createDirectory(directory.resolve("plugins"));
        Path outside = directory.resolve("external.jar");
        jar(outside, PluginContext.DESCRIPTOR_PATH);
        Files.createSymbolicLink(plugins.resolve("linked.jar"), outside);

        var entries = CompatibilityInventory.scan(plugins, directory.resolve("missing"));

        assertEquals(1, entries.size());
        assertEquals(UNREADABLE, entries.getFirst().status());
        assertTrue(entries.getFirst().ecosystems().isEmpty());
    }

    @Test
    void handlesMissingDirectoriesButReportsInvalidDirectoryConfiguration() throws IOException {
        Path plugins = directory.resolve("plugins");
        Path mods = directory.resolve("mods");
        assertTrue(CompatibilityInventory.scan(plugins, mods).isEmpty());

        Files.createFile(mods);
        assertThrows(NotDirectoryException.class, () -> CompatibilityInventory.scan(plugins, mods));
    }

    private static void jar(Path path, String... entries) throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            for (String name : entries) {
                zip.putNextEntry(new ZipEntry(name));
                if (!name.endsWith("/")) {
                    zip.write(new byte[]{(byte) 0xff});
                    zip.write("invalid extension metadata".getBytes(StandardCharsets.UTF_8));
                }
                zip.closeEntry();
            }
        }
    }
}
