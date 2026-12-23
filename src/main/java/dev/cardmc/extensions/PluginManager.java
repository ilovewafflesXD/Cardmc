package dev.cardmc.extensions;

import dev.cardmc.api.CardPlugin;
import dev.cardmc.api.PluginContext;
import net.minestom.server.MinecraftServer;
import net.minestom.server.event.Event;
import net.minestom.server.event.EventNode;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;
import java.util.ServiceConfigurationError;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Loads trusted native plugins once and disables them in reverse order during shutdown.
 */
public final class PluginManager implements AutoCloseable {
    private static final Logger LOGGER = Logger.getLogger(PluginManager.class.getName());
    private static final Pattern PLUGIN_ID = Pattern.compile("[a-z][a-z0-9_-]{0,63}");
    private static final int MAX_DESCRIPTOR_BYTES = 16 * 1024;

    private final Path pluginDirectory;
    private final EventNode<Event> parentEvents;
    private final List<LoadedPlugin> enabled = new ArrayList<>();
    private boolean started;
    private boolean closed;

    /**
     * Creates a manager for an initialized Minestom server.
     */
    public PluginManager(Path pluginDirectory) {
        this(pluginDirectory, MinecraftServer.getGlobalEventHandler());
    }

    PluginManager(Path pluginDirectory, EventNode<Event> parentEvents) {
        this.pluginDirectory = Objects.requireNonNull(pluginDirectory).toAbsolutePath().normalize();
        this.parentEvents = Objects.requireNonNull(parentEvents);
    }

    /**
     * Enables native JARs in filename order. A bad plugin is reported and does not stop other plugins.
     */
    public synchronized void enableAll() throws IOException {
        if (started || closed) {
            throw new IllegalStateException("Plugin manager is already started or closed");
        }

        Files.createDirectories(pluginDirectory);
        List<Path> archives;
        try (var paths = Files.list(pluginDirectory)) {
            archives = paths.filter(PluginManager::isJar).sorted().toList();
        } catch (UncheckedIOException exception) {
            throw exception.getCause();
        }

        started = true;
        Set<String> ids = new HashSet<>();
        for (Path archive : archives) {
            try {
                Descriptor descriptor = readDescriptor(archive);
                if (descriptor == null) {
                    continue;
                }
                if (!ids.add(descriptor.id())) {
                    throw new IllegalArgumentException("duplicate plugin id " + descriptor.id());
                }
                enable(archive, descriptor);
                LOGGER.info(() -> "Enabled CardMC plugin " + descriptor.id() + " (" + descriptor.version() + ")");
            } catch (Exception | LinkageError | AssertionError | ServiceConfigurationError exception) {
                LOGGER.log(Level.WARNING, "Could not enable CardMC plugin from " + archive.getFileName(), exception);
            }
        }
    }

    private static boolean isJar(Path path) {
        return path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")
                && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS);
    }

    private static Descriptor readDescriptor(Path archive) throws IOException {
        try (JarFile jar = new JarFile(archive.toFile())) {
            var entry = jar.getJarEntry(PluginContext.DESCRIPTOR_PATH);
            if (entry == null) {
                return null;
            }
            try (var stream = jar.getInputStream(entry)) {
                byte[] content = stream.readNBytes(MAX_DESCRIPTOR_BYTES + 1);
                if (content.length > MAX_DESCRIPTOR_BYTES) {
                    throw new IllegalArgumentException(PluginContext.DESCRIPTOR_PATH + " is larger than 16 KiB");
                }
                var properties = new Properties();
                properties.load(new StringReader(new String(content, StandardCharsets.UTF_8)));
                String id = properties.getProperty("id", "").strip();
                String main = properties.getProperty("main", "").strip();
                String version = properties.getProperty("version", "unspecified").strip();
                if (!PLUGIN_ID.matcher(id).matches()) {
                    throw new IllegalArgumentException("id must match " + PLUGIN_ID.pattern());
                }
                if (main.isEmpty()) {
                    throw new IllegalArgumentException("main must name the CardPlugin implementation class");
                }
                return new Descriptor(id, main, version);
            }
        }
    }

    private void enable(Path archive, Descriptor descriptor) throws Exception {
        EventNode<Event> events = EventNode.all("cardmc:" + descriptor.id());
        var loader = new URLClassLoader(descriptor.id(), new URL[]{archive.toUri().toURL()},
                CardPlugin.class.getClassLoader());
        CardPlugin plugin = null;
        boolean success = false;
        try {
            Class<?> main = Class.forName(descriptor.main(), false, loader);
            if (main.getClassLoader() != loader) {
                throw new IllegalArgumentException("main must be loaded from the plugin class path");
            }
            var constructor = main.asSubclass(CardPlugin.class).getConstructor();
            Path dataDirectory = Files.createDirectories(pluginDirectory.resolve("data").resolve(descriptor.id()));
            var context = new PluginContext(descriptor.id(), descriptor.version(), dataDirectory,
                    Logger.getLogger("cardmc.plugin." + descriptor.id()), events);
            plugin = constructor.newInstance();
            plugin.onEnable(context);
            parentEvents.addChild(events);
            enabled.add(new LoadedPlugin(descriptor.id(), plugin, loader, events));
            success = true;
        } finally {
            if (!success) {
                parentEvents.removeChild(events);
                disable(descriptor.id(), plugin, loader);
            }
        }
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        for (LoadedPlugin loaded : enabled.reversed()) {
            parentEvents.removeChild(loaded.events());
            disable(loaded.id(), loaded.plugin(), loaded.loader());
        }
        enabled.clear();
    }

    private static void disable(String id, CardPlugin plugin, URLClassLoader loader) {
        try (loader) {
            if (plugin != null) {
                plugin.onDisable();
            }
        } catch (Exception | LinkageError | AssertionError | ServiceConfigurationError exception) {
            LOGGER.log(Level.WARNING, "Could not cleanly disable CardMC plugin " + id, exception);
        }
    }

    private record Descriptor(String id, String main, String version) {
    }

    private record LoadedPlugin(String id, CardPlugin plugin, URLClassLoader loader, EventNode<Event> events) {
    }
}
