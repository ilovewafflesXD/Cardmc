package dev.cardmc.extensions;

import dev.cardmc.api.CardPlugin;
import dev.cardmc.api.PluginContext;
import net.minestom.server.event.EventNode;
import net.minestom.server.event.server.ServerTickMonitorEvent;
import net.minestom.server.monitoring.TickMonitor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginManagerTest {
    @TempDir
    Path temp;

    @Test
    void enablesNativePluginsAndDetachesTheirEventsInReverseOrderAtShutdown() throws Exception {
        Path plugins = Files.createDirectory(temp.resolve("plugins"));
        byte[] pluginClass = compileFixture();
        writePlugin(plugins.resolve("b.JAR"), "beta", pluginClass);
        writePlugin(plugins.resolve("a.jar"), "alpha", pluginClass);
        var events = EventNode.all("test root");
        Path trace = plugins.resolve("data/lifecycle.txt");

        try (var manager = new PluginManager(plugins, events)) {
            manager.enableAll();
            assertEquals(List.of("enable alpha 1.0", "enable beta 1.0"), Files.readAllLines(trace));
            assertTrue(Files.isDirectory(plugins.resolve("data/alpha")));
            assertTrue(Files.isDirectory(plugins.resolve("data/beta")));
            assertEquals(2, events.getChildren().size());

            events.call(new ServerTickMonitorEvent(new TickMonitor(1, 2)));
            assertTrue(Files.exists(plugins.resolve("data/alpha/event.txt")));
            assertTrue(Files.exists(plugins.resolve("data/beta/event.txt")));

            manager.close();
        }

        events.call(new ServerTickMonitorEvent(new TickMonitor(1, 2)));
        assertEquals("called", Files.readString(plugins.resolve("data/alpha/event.txt")));
        assertEquals("called", Files.readString(plugins.resolve("data/beta/event.txt")));
        assertEquals(List.of("enable alpha 1.0", "enable beta 1.0", "disable beta", "disable alpha"),
                Files.readAllLines(trace));
    }

    @Test
    void isolatesFailedPluginsAndIgnoresForeignOrMalformedDescriptors() throws Exception {
        Path plugins = Files.createDirectory(temp.resolve("plugins"));
        byte[] pluginClass = compileFixture();
        writePlugin(plugins.resolve("1-failing.jar"), "failure", pluginClass);
        writeJar(plugins.resolve("2-fabric.jar"), "fabric.mod.json", "{\"id\":\"foreign\"}", pluginClass);
        writePlugin(plugins.resolve("3-invalid.jar"), "../escape", pluginClass);
        writePlugin(plugins.resolve("4-working.jar"), "working", pluginClass);
        writePlugin(plugins.resolve("5-duplicate.jar"), "working", pluginClass);
        var events = EventNode.all("test root");

        try (var manager = new PluginManager(plugins, events)) {
            manager.enableAll();
            assertEquals(1, events.getChildren().size());
            events.call(new ServerTickMonitorEvent(new TickMonitor(1, 2)));
            assertFalse(Files.exists(plugins.resolve("data/failure/event.txt")));
            assertFalse(Files.exists(plugins.resolve("escape")));
            assertTrue(Files.exists(plugins.resolve("data/working/event.txt")));
        }

        assertEquals(List.of("enable failure 1.0", "disable failure", "enable working 1.0", "disable working"),
                Files.readAllLines(plugins.resolve("data/lifecycle.txt")));
    }

    private static void writePlugin(Path target, String id, byte[] pluginClass) throws IOException {
        writeJar(target, PluginContext.DESCRIPTOR_PATH,
                "id=" + id + "\nmain=example.SamplePlugin\nversion=1.0\n", pluginClass);
    }

    private static void writeJar(Path target, String path, String descriptor, byte[] pluginClass) throws IOException {
        try (var jar = new JarOutputStream(Files.newOutputStream(target))) {
            jar.putNextEntry(new JarEntry(path));
            jar.write(descriptor.getBytes(StandardCharsets.UTF_8));
            jar.closeEntry();
            jar.putNextEntry(new JarEntry("example/SamplePlugin.class"));
            jar.write(pluginClass);
            jar.closeEntry();
        }
    }

    private byte[] compileFixture() throws Exception {
        Path source = temp.resolve("SamplePlugin.java");
        Files.writeString(source, """
                package example;

                import dev.cardmc.api.CardPlugin;
                import dev.cardmc.api.PluginContext;
                import net.minestom.server.event.server.ServerTickMonitorEvent;
                import java.io.IOException;
                import java.io.UncheckedIOException;
                import java.nio.file.Files;
                import java.nio.file.StandardOpenOption;

                public class SamplePlugin implements CardPlugin {
                    private PluginContext context;

                    public void onEnable(PluginContext context) throws IOException {
                        this.context = context;
                        trace("enable " + context.id() + " " + context.version());
                        context.events().addListener(ServerTickMonitorEvent.class, event -> {
                            try {
                                Files.writeString(context.dataDirectory().resolve("event.txt"), "called",
                                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                            } catch (IOException exception) {
                                throw new UncheckedIOException(exception);
                            }
                        });
                        if (context.id().equals("failure")) {
                            throw new IllegalStateException("fixture failure");
                        }
                    }

                    public void onDisable() throws IOException {
                        trace("disable " + context.id());
                    }

                    private void trace(String message) throws IOException {
                        Files.writeString(context.dataDirectory().getParent().resolve("lifecycle.txt"),
                                message + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                    }
                }
                """);
        Path classes = Files.createDirectory(temp.resolve("fixture-classes"));
        String classpath = classpathEntry(CardPlugin.class) + File.pathSeparator + classpathEntry(EventNode.class);
        var compiler = ToolProvider.getSystemJavaCompiler();
        assertEquals(0, compiler.run(null, null, null, "-classpath", classpath, "-d", classes.toString(),
                source.toString()));
        return Files.readAllBytes(classes.resolve("example/SamplePlugin.class"));
    }

    private static Path classpathEntry(Class<?> type) throws Exception {
        return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
    }
}
