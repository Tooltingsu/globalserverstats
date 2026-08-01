plugins {
    java
}

dependencies {
    compileOnly(files(
        rootProject.file("../libs/adventure-api-4.24.0.jar"),
        rootProject.file("../libs/adventure-key-4.24.0.jar"),
        rootProject.file("../libs/adventure-text-serializer-legacy-4.24.0.jar"),
        rootProject.file("../libs/examination-api-1.3.0.jar"),
        rootProject.file("../libs/examination-string-1.3.0.jar"),
        rootProject.file("../libs/guice-7.0.0.jar"),
        rootProject.file("../libs/slf4j-api-2.0.16.jar")
    ))

    val localVelocityApi = rootProject.file("../libs/velocity-api-3.4.0.jar")
    if (localVelocityApi.exists()) {
        compileOnly(files(localVelocityApi))
    } else {
        compileOnly("com.velocitypowered:velocity-api:3.4.0")
    }
    implementation(project(":common"))
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("velocity-plugin.json") {
        expand("version" to project.version)
    }
}

tasks.jar {
    archiveBaseName.set("GlobalServerStats-Velocity")
    from(project(":common").sourceSets.main.get().output)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}
