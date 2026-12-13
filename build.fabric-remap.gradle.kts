// Fabric — 1.x (obfuscated Minecraft): Loom remap + resmi Mojang eşlemeleri, mod bağımlılıkları mod* ile.
plugins {
    id("net.fabricmc.fabric-loom-remap")
}

repositories {
    // Mod Menu (Fabric, isteğe bağlı ayar ekranı). Yeni bağımlılıkların maven'ları buraya.
    maven("https://maven.terraformersmc.com/releases/") { name = "TerraformersMC" }
    // Modrinth maven: maven.modrinth:<proje>:<sürüm-kimliği>
    exclusiveContent {
        forRepository { maven("https://api.modrinth.com/maven") { name = "Modrinth" } }
        filter { includeGroup("maven.modrinth") }
    }
    mavenCentral()
}

dependencies {
    minecraft("com.mojang:minecraft:${property("deps.minecraft")}")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:${property("deps.fabric_loader")}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${property("deps.fabric_api")}")
    modCompileOnly(property("deps.modmenu").toString())
    if (name == "1.21.5-fabric") {
        modCompileOnly("maven.modrinth:9eGKb6K1:suJqF5xU")
        if (providers.gradleProperty("sayitVoiceChatTest").isPresent) {
            modRuntimeOnly("maven.modrinth:9eGKb6K1:suJqF5xU")
        }
    }
}

// Test oyunu hep aynı oyuncu adıyla açılsın (dünya verisi aynı oyuncuya bağlı kalır).
loom {
    runs {
        named("client") { programArgs("--username", "SpicesFire") }
    }
}

extra["releaseJar"] = "remapJar"
apply(from = rootProject.file("gradle/common.gradle.kts"))

if (name == "1.21.5-fabric") {
    fabricApi.configureTests {
        createSourceSet = true
        modId = "sayitenglish_test"
        eula = providers.environmentVariable("CI").map { it == "true" }.orElse(false)
    }
    // Fabric's test synchronizer can fail in CI during normal client network traffic (fabric-api#4415).
    loom.runs.matching { it.name == "clientGameTest" }.configureEach {
        vmArgs("-Dfabric.client.gametest.disableNetworkSynchronizer=true")
    }
    sourceSets.named("gametest") {
        java.setSrcDirs(listOf(rootProject.file("src/gametest/java")))
        resources.setSrcDirs(listOf(rootProject.file("src/gametest/resources")))
    }
}
