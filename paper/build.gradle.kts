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
        rootProject.file("../libs/slf4j-api-2.0.16.jar")
    ))

    val localPaperApi = rootProject.file("../libs/paper-api-1.21.8.jar")
    if (localPaperApi.exists()) {
        compileOnly(files(localPaperApi))
    } else {
        compileOnly("io.papermc.paper:paper-api:1.21.8-R0.1-SNAPSHOT")
    }
    implementation(project(":common"))
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("plugin.yml") {
        expand("version" to project.version)
    }
}

tasks.jar {
    archiveBaseName.set("GlobalServerStats-Paper")
    from(project(":common").sourceSets.main.get().output)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}
