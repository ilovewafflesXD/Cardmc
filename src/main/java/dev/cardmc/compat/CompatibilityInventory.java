package dev.cardmc.compat;

import dev.cardmc.api.PluginContext;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipFile;

/** Identifies common extension formats from JAR entry names without loading extensions. */
public final class CompatibilityInventory {
    private CompatibilityInventory() {
    }

    public enum Location {
        PLUGINS,
        MODS
    }

    public enum Status {
        NATIVE_CANDIDATE,
        MISPLACED,
        UNSUPPORTED,
        UNRECOGNIZED,
        UNREADABLE
    }

    public enum Ecosystem {
        CARDMC("CardMC", PluginContext.DESCRIPTOR_PATH),
        PAPER("Paper", "paper-plugin.yml"),
        BUKKIT("Bukkit/Spigot", "plugin.yml"),
        NEOFORGE("NeoForge", "META-INF/neoforge.mods.toml"),
        FORGE("Forge or legacy NeoForge", "META-INF/mods.toml"),
        LEGACY_FORGE("Legacy Forge", "mcmod.info"),
        FABRIC("Fabric", "fabric.mod.json"),
        QUILT("Quilt", "quilt.mod.json");

        private final String displayName;
        private final String descriptor;

        Ecosystem(String displayName, String descriptor) {
            this.displayName = displayName;
            this.descriptor = descriptor;
        }

        public String displayName() {
            return displayName;
        }

        private boolean isPresent(ZipFile archive) {
            var entry = archive.getEntry(descriptor);
            return entry != null && !entry.isDirectory();
        }
    }

    public record Entry(Path path, Location location, Status status, List<Ecosystem> ecosystems, String message) {
        public Entry {
            ecosystems = List.copyOf(ecosystems);
        }
    }

    /**
     * Scans only immediate JARs. Missing directories are empty; other directory errors are propagated.
     * A native candidate still needs to pass validation by CardMC's plugin loader.
     */
    public static List<Entry> scan(Path pluginsDirectory, Path modsDirectory) throws IOException {
        var entries = new ArrayList<Entry>();
        scanDirectory(pluginsDirectory, Location.PLUGINS, entries);
        scanDirectory(modsDirectory, Location.MODS, entries);
        return List.copyOf(entries);
    }

    private static void scanDirectory(Path directory, Location location, List<Entry> entries) throws IOException {
        BasicFileAttributes attributes;
        try {
            attributes = Files.readAttributes(directory, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (NoSuchFileException missing) {
            return;
        }
        if (!attributes.isDirectory()) {
            throw new NotDirectoryException(directory.toString());
        }

        var paths = new ArrayList<Path>();
        try (var stream = Files.newDirectoryStream(directory,
                path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))) {
            stream.forEach(paths::add);
        } catch (DirectoryIteratorException failure) {
            throw failure.getCause();
        }
        paths.sort(Comparator.comparing(path -> path.getFileName().toString()));
        for (var path : paths) {
            entries.add(inspect(path, location));
        }
    }

    private static Entry inspect(Path path, Location location) {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            return new Entry(path, location, Status.UNREADABLE, List.of(),
                    "Only regular JAR files are scanned; symbolic links are skipped.");
        }

        List<Ecosystem> ecosystems;
        try (var archive = new ZipFile(path.toFile())) {
            ecosystems = Arrays.stream(Ecosystem.values()).filter(ecosystem -> ecosystem.isPresent(archive)).toList();
        } catch (IOException failure) {
            return new Entry(path, location, Status.UNREADABLE, List.of(),
                    "Could not read this JAR. Check its permissions or replace it with a valid JAR.");
        }

        if (ecosystems.contains(Ecosystem.CARDMC)) {
            if (location == Location.MODS) {
                return new Entry(path, location, Status.MISPLACED, ecosystems,
                        "CardMC plugin descriptor found. Move this JAR to plugins/.");
            }
            if (ecosystems.size() > 1) {
                return new Entry(path, location, Status.NATIVE_CANDIDATE, ecosystems,
                        "CardMC plugin descriptor found. Only the CardMC descriptor is eligible for loading.");
            }
            return new Entry(path, location, Status.NATIVE_CANDIDATE, ecosystems,
                    "CardMC plugin descriptor found. The plugin loader will validate it at startup.");
        }
        if (ecosystems.isEmpty()) {
            return new Entry(path, location, Status.UNRECOGNIZED, ecosystems,
                    "No recognized extension descriptor found. Use a CardMC plugin to extend this server.");
        }
        String names = String.join(", ", ecosystems.stream().map(Ecosystem::displayName).toList());
        return new Entry(path, location, Status.UNSUPPORTED, ecosystems,
                "Detected " + names + " metadata. Use a server that implements the corresponding API or loader.");
    }
}
