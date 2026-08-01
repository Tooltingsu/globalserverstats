pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        gradlePluginPortal()
        mavenCentral()
    }
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "fabric-loom") {
                useModule("net.fabricmc:fabric-loom:${requested.version}")
            }
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
        maven("https://maven.fabricmc.net/")
    }
}

rootProject.name = "global-server-stats"

include("common", "velocity", "paper")

if (gradle.startParameter.projectProperties["skipFabric"] != "true") {
    include("fabric")
}

include("fabric12111")
project(":fabric12111").projectDir = file("1.21.11/fabric")

include("paper12111")
project(":paper12111").projectDir = file("1.21.11/paper")

include("velocity12111")
project(":velocity12111").projectDir = file("1.21.11/velocity")
