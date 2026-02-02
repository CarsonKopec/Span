plugins {
    id("java")
}

group = "dev.span"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
}

dependencies {
    implementation(project(":Network"))

}

tasks.test {
    useJUnitPlatform()
}