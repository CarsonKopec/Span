plugins {
    id("java")
}

group = "dev.span.network"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.bytedeco:javacv:1.5.8")
    implementation("org.bytedeco:ffmpeg:5.1-1.5.8")

    implementation(project(":Sender"))
    implementation(project(":Core"))
}

tasks.test {
    useJUnitPlatform()
}