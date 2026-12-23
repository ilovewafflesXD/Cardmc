package dev.cardmc.api;

import net.minestom.server.event.Event;
import net.minestom.server.event.EventNode;

import java.nio.file.Path;
import java.util.logging.Logger;

/**
 * A native plugin's metadata, storage directory, logger, and Minestom event node.
 * Listeners added to the event node are detached from the server before the plugin is disabled.
 */
public record PluginContext(String id, String version, Path dataDirectory, Logger logger, EventNode<Event> events) {
    public static final String DESCRIPTOR_PATH = "cardmc-plugin.properties";
}
