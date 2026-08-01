plugins {
    java
}

base {
    archivesName.set("GlobalServerStats-Paper-1.21.11")
}

sourceSets {
    main {
        java.setSrcDirs(listOf(rootProject.file("paper/src/main/java")))
        resources.setSrcDirs(listOf(rootProject.file("paper/src/main/resources")))
    }
}

dependencies {
    val localPaperBundle = listOf(
        rootProject.file("../libs/paper-api-1.21.11.jar"),
        rootProject.file("../libs/adventure-api-4.24.0.jar"),
        rootProject.file("../libs/adventure-key-4.24.0.jar"),
        rootProject.file("../libs/adventure-text-serializer-legacy-4.24.0.jar"),
        rootProject.file("../libs/examination-api-1.3.0.jar"),
        rootProject.file("../libs/examination-string-1.3.0.jar"),
        rootProject.file("../libs/slf4j-api-2.0.16.jar")
    )

    if (localPaperBundle.all { it.exists() }) {
        compileOnly(files(localPaperBundle))
    } else {
        compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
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
    from(project(":common").sourceSets.main.get().output)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.named<Jar>("sourcesJar") {
    from(project(":common").sourceSets.main.get().allSource)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}
