plugins {
    id("java-library")
    id("xyz.jpenilla.run-paper") version "3.1.0"
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    // Compiled against 1.21.11 so the plugin loads on every Paper from 1.21 up (api-version 1.21).
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks {
    // Bytecode for Java 21, which is what Paper 1.21.x runs on.
    withType<JavaCompile>().configureEach {
        options.release.set(21)
        options.encoding = "UTF-8"
    }

    runServer {
        minecraftVersion("1.21.11")
        jvmArgs("-Xms2G", "-Xmx2G")
    }

    // Optional local helper: after every jar build, copy it to a test server.
    // Skipped automatically when the folder does not exist (e.g. on another machine).
    val testServerPlugins = file("C:/dev/Projects/minecraft/builtbybit/OrdersSMP/server/plugins")
    val copyToServer by registering(Copy::class) {
        onlyIf { testServerPlugins.exists() }
        from(jar)
        into(testServerPlugins)
        rename { "LiteSMP.jar" }
    }

    jar {
        finalizedBy(copyToServer)
    }

    processResources {
        val props = mapOf("version" to version)
        filesMatching("plugin.yml") {
            expand(props)
        }
    }
}
