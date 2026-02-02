plugins {
    java
    id("com.gradleup.shadow") version "9.3.1"
}

group = "dev.span"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.bytedeco:javacv:1.5.8")
    implementation("org.bytedeco:ffmpeg:5.1-1.5.8")

    implementation("org.bytedeco:javacv-platform:1.5.8")
    implementation("org.bytedeco:ffmpeg-platform:5.1-1.5.8")
}

tasks.test {
    useJUnitPlatform()
}

tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
    archiveBaseName.set("span")
    archiveClassifier.set("")
    archiveVersion.set(version.toString())

    // Include all subproject outputs
    from(project.subprojects.map { it.sourceSets.main.get().output })

    // Include all subproject dependencies
    configurations = listOf(project.configurations.runtimeClasspath.get())

    manifest {
        attributes["Main-Class"] = "dev.span.Main"
    }
}

tasks.build {
    dependsOn(tasks.named("shadowJar"))
}