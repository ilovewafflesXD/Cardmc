<!-- coderabbit-ai-generated:v1 -->

# CardMC

CardMC is a standalone Minecraft Java Edition server for **1.21.11**. It uses [Minestom](https://minestom.net/) as a library and builds its own runnable JAR. It does not fork or launch Mojang's server, Paper, Spigot, or a mod loader.

This first version runs a flat creative world with multiplayer joining and an API for native CardMC plugins. The world is in memory: block changes are lost on restart. CardMC does not implement vanilla survival, world import, or Bedrock connections.

## Build and play

Install **JDK 25** and run from this checkout:

```sh
./gradlew build
java -jar build/libs/cardmc.jar --directory ./run
```

On Windows, use `gradlew.bat build`. The packaged JAR includes its Java dependencies; you only need Java 25 to run it. It creates the working directory, `server.properties`, and `plugins/` on first launch. In Minecraft Java Edition 1.21.11, choose **Multiplayer → Direct Connection** and enter `127.0.0.1:25565` from the same machine. Press Ctrl+C to stop the server.

| Setting | Default | Behavior |
| --- | --- | --- |
| `server-ip` | `127.0.0.1` | Bind address. To allow connections from other machines, choose a reachable address. |
| `server-port` | `25565` | Minecraft TCP port. Use `0` for an automatically selected port, printed at startup. |
| `online-mode` | `true` | Authenticate Minecraft accounts. Offline mode is restricted to loopback addresses and is intended for local testing. |
| `motd` | `CardMC` | Server list description. |
| `max-players` | `20` | Maximum number of admitted players. |

Restart to apply settings changes.

## Plugin and mod compatibility

| Ecosystem | CardMC 0.1 |
| --- | --- |
| CardMC | Loads native plugins from `plugins/`. |
| [Paper](https://docs.papermc.io/paper/dev/getting-started/paper-plugins/) and [Bukkit/Spigot](https://docs.papermc.io/paper/dev/plugin-yml/) | Identifies plugin metadata. Their APIs and loader are not implemented. |
| [Forge](https://docs.minecraftforge.net/en/latest/gettingstarted/modfiles/), [NeoForge](https://docs.neoforged.net/docs/gettingstarted/modfiles/), [Fabric](https://docs.fabricmc.net/develop/loader/fabric-mod-json), and Quilt | Identifies mod metadata. Their loaders and the vanilla server classes that mods target are not shipped. |

To inspect JARs in `plugins/` and `mods/` without starting the server or executing any extension code:

```sh
java -jar build/libs/cardmc.jar --directory ./run --check-compatibility
```

The report identifies formats by descriptor names. A native candidate still needs to pass startup validation. A Paper plugin can be ported by implementing a CardMC entry point and replacing its Bukkit/Paper calls. Existing mods that depend on vanilla internals or mixins need a compatible loader and server.

## Write a native plugin

Implement `dev.cardmc.api.CardPlugin` with a public no-argument constructor:

```java
package example;

import dev.cardmc.api.CardPlugin;
import dev.cardmc.api.PluginContext;
import net.minestom.server.event.player.PlayerSpawnEvent;

public final class WelcomePlugin implements CardPlugin {
    @Override
    public void onEnable(PluginContext context) {
        context.events().addListener(PlayerSpawnEvent.class, event -> {
            if (event.isFirstSpawn()) {
                event.getPlayer().sendMessage("Welcome to CardMC!");
            }
        });
    }
}
```

Save this as `WelcomePlugin.java`. Create a UTF-8 file named `cardmc-plugin.properties`:

```properties
id=welcome
main=example.WelcomePlugin
version=1.0
```

Build the plugin with JDK 25, then copy the JAR into the server's `plugins/` directory and restart:

```sh
javac -cp build/libs/cardmc.jar -d plugin-classes WelcomePlugin.java
jar --create --file welcome.jar -C plugin-classes . cardmc-plugin.properties
```

The descriptor goes at the root of the JAR. IDs are unique and match `[a-z][a-z0-9_-]{0,63}`. The context provides a logger, a data directory at `plugins/data/<id>/`, and a Minestom event node. Plugins enable before the server starts listening. Their event nodes detach before `onDisable()`; release directly registered commands, tasks, and other resources in that method. CardMC has no hot reload or dependency resolution between plugins. Only install native plugin JARs you trust: they run with the server process's permissions.
