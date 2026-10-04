
plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

tasks.withType<Test>().configureEach {
    useJUnit()
    javaLauncher.set(javaToolchains.launcherFor {
        languageVersion.set(JavaLanguageVersion.of(25))
    })
}

// JST needs Java 21 or newer. Use the selected Java 25 instead of downloading another runtime.
tasks.withType<com.gtnewhorizons.retrofuturagradle.mcp.JSTTransformerTask>().configureEach {
    javaLauncher.set(javaToolchains.launcherFor {
        languageVersion.set(JavaLanguageVersion.of(25))
    })
}
