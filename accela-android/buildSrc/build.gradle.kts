// Build logic for ACCELA Android (currently only the optional engine-payload staging task).
// Uses Gradle's bundled Kotlin DSL plugin: no external dependency downloads.
plugins {
    `kotlin-dsl`
}

repositories {
    mavenCentral()
}
