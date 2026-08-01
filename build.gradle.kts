plugins {
    java
}

allprojects {
    group = "com.codex.globalstats"
    version = "1.0.0"
}

subprojects {
    apply(plugin = "java")

    extensions.configure<JavaPluginExtension> {
        withSourcesJar()
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(21)
        options.compilerArgs.add("-proc:none")
        options.annotationProcessorPath = files()
        options.isIncremental = false
    }
}
