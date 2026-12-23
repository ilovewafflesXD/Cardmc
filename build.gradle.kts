import java.util.Properties

plugins {
    application
    id("com.gradleup.shadow") version "9.3.1"
}

group = "dev.cardmc"
version = "0.1.0"

val targets = Properties().apply {
    load(file("minecraft-versions.properties").reader(Charsets.UTF_8))
}
val minecraftVersion = providers.gradleProperty("minecraftVersion").get()
val (engine, protocol, platform) = targets.getProperty(minecraftVersion)?.split(',')
    ?: error("Unknown Minecraft version '$minecraftVersion'. See minecraft-versions.properties.")

layout.buildDirectory.set(layout.projectDirectory.dir("build/$minecraftVersion"))

sourceSets.main {
    java.srcDir("src/platform/$platform/java")
}

repositories {
    mavenCentral()
    if (minecraftVersion in listOf("1.20.3", "1.20.4")) {
        maven("https://jitpack.io") {
            content {
                includeModule("com.github.Minestom", "DependencyGetter")
                includeModule("com.github.MadMartian", "hydrazine-path-finding")
            }
        }
    }
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

application {
    mainClass = "dev.cardmc.CardMc"
}

dependencies {
    implementation("net.minestom:$engine")
    implementation("org.jetbrains:annotations:26.1.0")
    implementation("org.slf4j:slf4j-api:2.0.18")
    runtimeOnly("org.slf4j:slf4j-simple:2.0.18")

    testImplementation(platform("org.junit:junit-bom:5.14.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

tasks.processResources {
    inputs.property("minecraftVersion", minecraftVersion)
    inputs.property("minecraftProtocol", protocol)
    filesMatching("cardmc-target.properties") {
        expand("version" to minecraftVersion, "protocol" to protocol)
    }
}

tasks.test {
    useJUnitPlatform()
    systemProperty("cardmc.test.classpath", sourceSets.test.get().runtimeClasspath.asPath)
}

tasks.shadowJar {
    archiveFileName = "cardmc.jar"
    mergeServiceFiles()
    filesMatching("META-INF/services/**") {
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
    }
}
