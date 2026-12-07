plugins {
    java
}

group = "com.nqind"
version = "2.0.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    // Oldest API that has everything used here, so the jar loads on Velocity 3.1 and newer.
    // Gson, Guava and SLF4J come with Velocity; nothing is shaded into the jar.
    compileOnly("com.velocitypowered:velocity-api:3.1.1")
}

tasks.withType<JavaCompile> {
    options.release = 17
    options.encoding = "UTF-8"
}

tasks.processResources {
    val version = project.version
    inputs.property("version", version)
    filesMatching("velocity-plugin.json") {
        expand("version" to version)
    }
}
