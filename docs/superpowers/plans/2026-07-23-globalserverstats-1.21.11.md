# GlobalServerStats 1.21.11 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add independently buildable Fabric, Paper, and Velocity 1.21.11 artifacts while preserving the existing 1.21.8 modules and behavior.

**Architecture:** Keep `common` and the current platform source trees as the single implementation source. Add three version-specific Gradle modules under `1.21.11/` that reuse those source trees but compile and package them with 1.21.11 dependencies and distinct artifact names. Parameterize Fabric metadata so both 1.21.8 and 1.21.11 receive correct Minecraft requirements.

**Tech Stack:** Java 21, Gradle Kotlin DSL, Fabric Loom, Yarn mappings, Fabric API, Paper API, Velocity API.

---

## File Map

- Modify `settings.gradle.kts`: register the three 1.21.11 subprojects.
- Modify `fabric/build.gradle.kts`: expand the Fabric Minecraft dependency in resources.
- Modify `fabric/src/main/resources/fabric.mod.json`: replace the hard-coded Minecraft version with a Gradle token.
- Create `1.21.11/fabric/build.gradle.kts`: compile shared Fabric sources against Minecraft 1.21.11.
- Create `1.21.11/paper/build.gradle.kts`: compile shared Paper sources against Paper 1.21.11.
- Create `1.21.11/velocity/build.gradle.kts`: package the shared Velocity implementation as the 1.21.11 distribution.
- Modify `README.md`: document both supported versions and the new artifact names.

The source trees under `fabric/src`, `paper/src`, and `velocity/src` remain the authoritative implementation. Version-specific Java copies are not created unless compilation proves an API incompatibility that cannot be expressed in shared code.

### Task 1: Register Versioned Modules

**Files:**
- Modify: `settings.gradle.kts`

- [ ] **Step 1: Verify the modules do not yet exist**

Run:

```powershell
& 'C:\Users\30344\Documents\GitHub\HAW\HAW\gradlew.bat' -p 'C:\Users\30344\Documents\Codex\2026-06-19\valocity-1-21-8fabric-1-21\work\global-server-stats' :fabric12111:tasks
```

Expected: Gradle reports that project `fabric12111` is not found.

- [ ] **Step 2: Register all three projects**

Append this to `settings.gradle.kts`:

```kotlin
include("fabric12111")
project(":fabric12111").projectDir = file("1.21.11/fabric")

include("paper12111")
project(":paper12111").projectDir = file("1.21.11/paper")

include("velocity12111")
project(":velocity12111").projectDir = file("1.21.11/velocity")
```

- [ ] **Step 3: Verify project discovery**

Run:

```powershell
& 'C:\Users\30344\Documents\GitHub\HAW\HAW\gradlew.bat' -p 'C:\Users\30344\Documents\Codex\2026-06-19\valocity-1-21-8fabric-1-21\work\global-server-stats' projects
```

Expected: `fabric12111`, `paper12111`, and `velocity12111` appear in the project list. Configuration may still fail until their build files are added in the next tasks.

### Task 2: Add Fabric 1.21.11 Build

**Files:**
- Modify: `fabric/build.gradle.kts`
- Modify: `fabric/src/main/resources/fabric.mod.json`
- Create: `1.21.11/fabric/build.gradle.kts`

- [ ] **Step 1: Parameterize Fabric metadata**

Change the existing `fabric.mod.json` dependency to:

```json
"minecraft": "${minecraft_version}"
```

Update the existing Fabric resource task to provide the old version explicitly:

```kotlin
tasks.processResources {
    inputs.property("version", project.version)
    inputs.property("minecraft_version", "1.21.8")
    filesMatching("fabric.mod.json") {
        expand(
            "version" to project.version,
            "minecraft_version" to "1.21.8"
        )
    }
}
```

- [ ] **Step 2: Create the 1.21.11 Fabric module**

Create `1.21.11/fabric/build.gradle.kts` with:

```kotlin
plugins {
    id("fabric-loom") version "1.15-SNAPSHOT"
}

sourceSets {
    main {
        java.setSrcDirs(listOf(rootProject.file("fabric/src/main/java")))
        resources.setSrcDirs(listOf(rootProject.file("fabric/src/main/resources")))
    }
}

dependencies {
    minecraft("com.mojang:minecraft:1.21.11")
    mappings("net.fabricmc:yarn:1.21.11+build.6:v2")
    modImplementation("net.fabricmc:fabric-loader:0.19.3")
    modImplementation("net.fabricmc.fabric-api:fabric-api:0.141.4+1.21.11")

    implementation(project(":common"))
    include(project(":common"))
}

tasks.processResources {
    inputs.property("version", project.version)
    inputs.property("minecraft_version", "1.21.11")
    filesMatching("fabric.mod.json") {
        expand(
            "version" to project.version,
            "minecraft_version" to "1.21.11"
        )
    }
}

tasks.jar {
    archiveBaseName.set("GlobalServerStats-Fabric-1.21.11")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}
```

- [ ] **Step 3: Compile Fabric 1.21.11**

Run:

```powershell
& 'C:\Users\30344\Documents\GitHub\HAW\HAW\gradlew.bat' --no-daemon -p 'C:\Users\30344\Documents\Codex\2026-06-19\valocity-1-21-8fabric-1-21\work\global-server-stats' :fabric12111:build
```

Expected: `1.21.11/fabric/build/libs/GlobalServerStats-Fabric-1.21.11-1.0.0.jar` is created. If Minecraft mappings expose a compile-time API change, keep the 1.21.8 source untouched and add only the differing 1.21.11 class under `1.21.11/fabric/src/main/java` while excluding its shared counterpart from this module.

### Task 3: Add Paper 1.21.11 Build

**Files:**
- Create: `1.21.11/paper/build.gradle.kts`

- [ ] **Step 1: Create the Paper module**

Create `1.21.11/paper/build.gradle.kts` with:

```kotlin
plugins {
    java
}

sourceSets {
    main {
        java.setSrcDirs(listOf(rootProject.file("paper/src/main/java")))
        resources.setSrcDirs(listOf(rootProject.file("paper/src/main/resources")))
    }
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

    val localPaperApi = rootProject.file("../libs/paper-api-1.21.11.jar")
    if (localPaperApi.exists()) {
        compileOnly(files(localPaperApi))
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
    archiveBaseName.set("GlobalServerStats-Paper-1.21.11")
    from(project(":common").sourceSets.main.get().output)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}
```

- [ ] **Step 2: Compile Paper 1.21.11**

Run:

```powershell
& 'C:\Users\30344\Documents\GitHub\HAW\HAW\gradlew.bat' --no-daemon -p 'C:\Users\30344\Documents\Codex\2026-06-19\valocity-1-21-8fabric-1-21\work\global-server-stats' :paper12111:build
```

Expected: `1.21.11/paper/build/libs/GlobalServerStats-Paper-1.21.11-1.0.0.jar` is created with `plugin.yml` and the common classes.

### Task 4: Add Velocity 1.21.11 Build

**Files:**
- Create: `1.21.11/velocity/build.gradle.kts`

- [ ] **Step 1: Create the Velocity module**

Create `1.21.11/velocity/build.gradle.kts` with:

```kotlin
plugins {
    java
}

sourceSets {
    main {
        java.setSrcDirs(listOf(rootProject.file("velocity/src/main/java")))
        resources.setSrcDirs(listOf(rootProject.file("velocity/src/main/resources")))
    }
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
    archiveBaseName.set("GlobalServerStats-Velocity-1.21.11")
    from(project(":common").sourceSets.main.get().output)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}
```

- [ ] **Step 2: Compile Velocity 1.21.11**

Run:

```powershell
& 'C:\Users\30344\Documents\GitHub\HAW\HAW\gradlew.bat' --no-daemon -p 'C:\Users\30344\Documents\Codex\2026-06-19\valocity-1-21-8fabric-1-21\work\global-server-stats' :velocity12111:build
```

Expected: `1.21.11/velocity/build/libs/GlobalServerStats-Velocity-1.21.11-1.0.0.jar` is created with `velocity-plugin.json` and the common classes.

### Task 5: Document and Package the Release

**Files:**
- Modify: `README.md`
- Create build output directory: `../../outputs/1.21.11`

- [ ] **Step 1: Update supported-version documentation**

Document that 1.21.8 remains available and that Fabric, Paper, and Velocity 1.21.11 artifacts are built from the new modules. Include the three new artifact names and their deployment directories.

- [ ] **Step 2: Build all new modules together**

Run:

```powershell
& 'C:\Users\30344\Documents\GitHub\HAW\HAW\gradlew.bat' --no-daemon -p 'C:\Users\30344\Documents\Codex\2026-06-19\valocity-1-21-8fabric-1-21\work\global-server-stats' :fabric12111:build :paper12111:build :velocity12111:build
```

Expected: all three tasks finish with `BUILD SUCCESSFUL`.

- [ ] **Step 3: Verify old modules still compile**

Run:

```powershell
& 'C:\Users\30344\Documents\GitHub\HAW\HAW\gradlew.bat' --no-daemon -p 'C:\Users\30344\Documents\Codex\2026-06-19\valocity-1-21-8fabric-1-21\work\global-server-stats' :fabric:build :paper:build :velocity:build
```

Expected: existing 1.21.8 artifacts still build successfully.

- [ ] **Step 4: Inspect and copy artifacts**

Use `jar tf` to verify each JAR contains its platform descriptor and `com/codex/globalstats/common/StatsReporter.class`. Copy the three JARs into:

```text
C:\Users\30344\Documents\Codex\2026-06-19\valocity-1-21-8fabric-1-21\outputs\1.21.11
```

Create `GlobalServerStats-1.21.11-1.0.0.zip` containing the three JARs and the deployment instructions.

## Repository Note

This source directory is not a Git repository, and the user did not request commits. Do not initialize Git or create commits as part of this plan.
