import org.gradle.language.jvm.tasks.ProcessResources

plugins {
    java
}

group = "ru.doksi"
version = "1.7.0"

description = "HungerGames for Paper 26.2 by Dok_Si"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://maven.maxhenkel.de/repository/public")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.2.build.+")
    // Только для компиляции: на сервере API предоставляет сам simple-voice-chat.
    compileOnly("de.maxhenkel.voicechat:voicechat-api:2.5.0")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

tasks.named<ProcessResources>("processResources") {
    filesMatching("plugin.yml") {
        expand("version" to project.version)
    }
}
