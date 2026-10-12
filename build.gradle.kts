
plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

// Pure Java protocol code is identical in both existing mods; it has no game-side dependencies.
sourceSets.main.get().java.srcDir("web-account-common/src/main/java")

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

// A separate server-only diagnostic mod, with no Minecraft class/member references to reobfuscate.
val portProbe = sourceSets.create("portProbe") {
    java.setSrcDirs(listOf("port-probe/src/main/java", "web-account-common/src/main/java"))
    resources.setSrcDirs(listOf("port-probe/src/main/resources"))
    compileClasspath += sourceSets.main.get().compileClasspath
}
val portProbeTest = sourceSets.create("portProbeTest") {
    java.setSrcDirs(listOf("port-probe/src/test/java"))
    compileClasspath += portProbe.output + sourceSets.test.get().compileClasspath
    runtimeClasspath += portProbe.output + sourceSets.test.get().runtimeClasspath
}
configurations[portProbe.annotationProcessorConfigurationName].extendsFrom(configurations.annotationProcessor.get())
configurations[portProbeTest.annotationProcessorConfigurationName].extendsFrom(configurations.testAnnotationProcessor.get())
tasks.named<JavaCompile>(portProbe.compileJavaTaskName) {
    options.release.set(8)
}
val testPortProbe = tasks.register<Test>("testPortProbe") {
    description = "Verify the standalone Minecraft-port HTTP probe."
    testClassesDirs = portProbeTest.output.classesDirs
    classpath = portProbeTest.runtimeClasspath
    inputs.files(fileTree("build/libs") { include("gtnh-mod-sync-*.exe") })
    inputs.files(fileTree("build/updater/Release") { include("sync_tests.exe") })
}
val portProbeConfig = tasks.register<Copy>("portProbeConfig") {
    from("examples/singleporthttpprobe-tls.cfg")
    from("examples/singleporthttpprobe-auth.cfg")
    into(layout.buildDirectory.dir("libs"))
}
testPortProbe.configure {
    mustRunAfter(portProbeConfig)
}
tasks.named("reobfJar") {
    mustRunAfter(portProbeConfig)
}
tasks.register<Jar>("portProbeJar") {
    description = "Build the standalone server-only HTTP probe without bundling Factory Automation."
    dependsOn(testPortProbe, portProbeConfig)
    archiveFileName.set("singleport-http-probe-0.5.1.jar")
    from(portProbe.output)
    manifest.attributes(
        "FMLCorePlugin" to "dev.gtnh.portprobe.core.PortProbeLoadingPlugin",
        "FMLCorePluginContainsFMLMod" to "true"
    )
}

extensions.configure<com.diffplug.gradle.spotless.SpotlessExtension> {
    java {
        target("src/*/java/**/*.java", "port-probe/src/*/java/**/*.java", "web-account-common/src/*/java/**/*.java")
    }
}
