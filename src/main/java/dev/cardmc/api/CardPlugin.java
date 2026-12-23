package dev.cardmc.api;

/**
 * Entry point for a native CardMC plugin. The implementation must have a public no-argument constructor.
 */
public interface CardPlugin {
    /**
     * Configures the plugin before its event node starts receiving server events.
     */
    void onEnable(PluginContext context) throws Exception;

    /**
     * Releases plugin resources. Also called if {@link #onEnable(PluginContext)} throws,
     * so implementations should handle partially initialized state.
     */
    default void onDisable() throws Exception {
    }
}
