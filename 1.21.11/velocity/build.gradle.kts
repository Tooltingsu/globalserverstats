plugins {
    java
}

base {
    archivesName.set("GlobalServerStats-Velocity-1.21.11")
}

sourceSets {
    main {
        java.setSrcDirs(listOf(rootProject.file("velocity/src/main/java")))
        resources.setSrcDirs(listOf(rootProject.file("velocity/src/main/resources")))
    }
}

dependencies {
    val localVelocityBundle = listOf(
        rootProject.file("../libs/velocity-api-3.4.0.jar"),
        rootProject.file("../libs/adventure-api-4.24.0.jar"),
        rootProject.file("../libs/adventure-key-4.24.0.jar"),
        rootProject.file("../libs/adventure-text-serializer-legacy-4.24.0.jar"),
        rootProject.file("../libs/examination-api-1.3.0.jar"),
        rootProject.file("../libs/examination-string-1.3.0.jar"),
        rootProject.file("../libs/guice-7.0.0.jar"),
        rootProject.file("../libs/slf4j-api-2.0.16.jar")
    )

    if (localVelocityBundle.all { it.exists() }) {
        compileOnly(files(localVelocityBundle))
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
    from(project(":common").sourceSets.main.get().output)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.named<Jar>("sourcesJar") {
    from(project(":common").sourceSets.main.get().allSource)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}
