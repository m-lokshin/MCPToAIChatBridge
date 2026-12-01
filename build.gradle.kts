plugins {
    java
    application
    id("com.gradleup.shadow") version "9.0.2"
}

group = "mcptoai"
version = "1.0.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(platform("io.modelcontextprotocol.sdk:mcp-bom:2.0.0"))
    implementation("io.modelcontextprotocol.sdk:mcp")

    // Config/CDP/parser use Jackson 2 APIs
    implementation("com.fasterxml.jackson.core:jackson-databind:2.19.0")
    implementation("org.slf4j:slf4j-simple:2.0.17")

    testImplementation("org.junit.jupiter:junit-jupiter:5.12.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    mainClass.set("mcptoai.Main")
}

tasks.test {
    useJUnitPlatform()
}

tasks.shadowJar {
    archiveClassifier.set("")
    mergeServiceFiles()
}

// Avoid two jars in build/libs; shadowJar replaces the plain jar output.
tasks.named<Jar>("jar") {
    enabled = false
}

// application plugin (startScripts/dist*) reads build/libs; declare the producer.
tasks.named("startScripts") { dependsOn(tasks.shadowJar) }
tasks.named("distTar") { dependsOn(tasks.shadowJar) }
tasks.named("distZip") { dependsOn(tasks.shadowJar) }

tasks.build {
    dependsOn(tasks.shadowJar)
}
