<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:e5d45209678153455c55896a6e8dccd67d60dd57d375512c2e4f1bcbd6ba6f0e -->

# CardMC

CardMC is a standalone Minecraft Java Edition server. It uses [Minestom](https://minestom.net/) as a library and builds its own runnable JAR. It does not fork or launch Mojang's server, Paper, Spigot, or a mod loader.

CardMC runs a flat creative world with multiplayer joining and an API for native CardMC plugins. The world is in memory: block changes are lost on restart. CardMC does not implement vanilla survival, world import, or Bedrock connections.

## Build and play

Install **JDK 25**. The branch's default Minecraft version is set in [gradle.properties](gradle.properties). Build and run its JAR:

```sh
./gradlew build
java -jar "build/<minecraft-version>/libs/cardmc.jar" --directory ./run
```

Replace `<minecraft-version>` with the version in `gradle.properties`. On Windows, use `gradlew.bat build`. The packaged JAR includes its Java dependencies; you only need Java 25 to run it. It creates the working directory, `server.properties`, and `plugins/` on first launch. In the matching Minecraft Java Edition client, choose **Multiplayer → Direct Connection** and enter `127.0.0.1:25565` from the same machine. Press Ctrl+C to stop the server.

| Setting | Default | Behavior |
| --- | --- | --- |
| `server-ip` | `127.0.0.1` | Bind address. To allow connections from other machines, choose a reachable address. |
| `server-port` | `25565` | Minecraft TCP port. Use `0` for an automatically selected port, printed at startup. |
| `online-mode` | `true` | Authenticate Minecraft accounts. Offline mode is restricted to loopback addresses and is intended for local testing. |
| `motd` | `CardMC` | Server list description. |
| `max-players` | `20` | Maximum number of admitted players. |

Restart to apply settings changes.

## Minecraft versions

`main` defaults to the latest release. Older releases have an `mc/<minecraft-version>` branch. The targets, engine versions, and Java Edition protocol numbers are pinned in [minecraft-versions.properties](minecraft-versions.properties). Some patch releases share a protocol and use the same engine. <!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:38c44268e769d604359df40161334a2cdde7828141a02e54fb420e79dab84ff8 -->

CardMC does not translate between different protocol numbers. The oldest target is 1.20.3; 1.20.2 and earlier are outside this build matrix.

<!-- /coderabbit-ai-generated:v1 -->

Build another version from any branch without changing its default:

```sh
./gradlew -PminecraftVersion=1.21.11 build
java -jar build/1.21.11/libs/cardmc.jar --directory ./run-1.21.11
```

To test and package all listed builds on a system with a POSIX shell, run `scripts/build-versions.sh`. Each target has its own directory under `build/`. Build native plugins against the JAR for the server version you plan to use. Minestom APIs can differ between releases.

## Plugin and mod compatibility

| Ecosystem | CardMC 0.1 |
| --- | --- |
| CardMC | Loads native plugins from `plugins/`. |
| [Paper](https://docs.papermc.io/paper/dev/getting-started/paper-plugins/) and [Bukkit/Spigot](https://docs.papermc.io/paper/dev/plugin-yml/) | Identifies plugin metadata. Their APIs and loader are not implemented. |
| [Forge](https://docs.minecraftforge.net/en/latest/gettingstarted/modfiles/), [NeoForge](https://docs.neoforged.net/docs/gettingstarted/modfiles/), [Fabric](https://docs.fabricmc.net/develop/loader/fabric-mod-json), and Quilt | Identifies mod metadata. Their loaders and the vanilla server classes that mods target are not shipped. |

To inspect JARs in `plugins/` and `mods/` without starting the server or executing any extension code:

```sh
java -jar "build/<minecraft-version>/libs/cardmc.jar" --directory ./run --check-compatibility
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
javac -cp "build/<minecraft-version>/libs/cardmc.jar" -d plugin-classes WelcomePlugin.java
jar --create --file welcome.jar -C plugin-classes . cardmc-plugin.properties
```

The descriptor goes at the root of the JAR. IDs are unique and match `[a-z][a-z0-9_-]{0,63}`. The context provides a logger, a data directory at `plugins/data/<id>/`, and a Minestom event node. Plugins enable before the server starts listening. Their event nodes detach before `onDisable()`; release directly registered commands, tasks, and other resources in that method. CardMC has no hot reload or dependency resolution between plugins. Only install native plugin JARs you trust: they run with the server process's permissions.


<!-- /coderabbit-ai-generated:v1 -->