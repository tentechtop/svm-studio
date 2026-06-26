plugins {
    kotlin("jvm") version "1.9.24"
    id("org.jetbrains.intellij") version "1.17.4"
}

group = "studio.svm"
version = "0.1.0"

repositories {
    mavenCentral()
}

dependencies {
    implementation("io.nayuki:qrcodegen:1.8.0")
}

kotlin {
    jvmToolchain(17)
}

intellij {
    version.set("2023.2")
    type.set("IC")
}

tasks {
    patchPluginXml {
        sinceBuild.set("232")
    }

    buildSearchableOptions {
        enabled = false
    }
}
