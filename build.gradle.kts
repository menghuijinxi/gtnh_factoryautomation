
plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

apply(from = "ae-chinese-numbers/build.gradle")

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

// The existing server-only update mod also owns the common web catalog.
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
sourceSets.main.get().compileClasspath += portProbe.output
sourceSets.test.get().compileClasspath += portProbe.output
sourceSets.test.get().runtimeClasspath += portProbe.output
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
tasks.register<JavaExec>("webBrowserSmoke") {
    description = "Start the disposable localhost HTTPS browser fixture, never a production server."
    dependsOn(tasks.named(portProbeTest.classesTaskName))
    classpath = portProbeTest.runtimeClasspath
    mainClass.set("dev.gtnh.portprobe.auth.BrowserSmokeServer")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) })
    jvmArgs("-Djava.awt.headless=true")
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
val portProbeDevJar = tasks.register<org.gradle.jvm.tasks.Jar>("portProbeDevJar") {
    description = "Build the standalone server-only HTTP probe without bundling Factory Automation."
    dependsOn(testPortProbe, portProbeConfig)
    archiveFileName.set("singleport-http-probe-0.7.21-dev.jar")
    from(portProbe.output)
    manifest.attributes(
        "FMLCorePlugin" to "dev.gtnh.portprobe.core.PortProbeLoadingPlugin",
        "FMLCorePluginContainsFMLMod" to "true"
    )
}

tasks.register<com.gtnewhorizons.retrofuturagradle.mcp.ReobfuscatedJar>("portProbeJar") {
    val base = tasks.named<com.gtnewhorizons.retrofuturagradle.mcp.ReobfuscatedJar>("reobfJar")
    setInputJarFromTask(portProbeDevJar)
    archiveFileName.set("singleport-http-probe-0.7.21.jar")
    mcVersion.set(base.flatMap { it.mcVersion })
    srg.set(base.flatMap { it.srg })
    fieldCsv.set(base.flatMap { it.fieldCsv })
    methodCsv.set(base.flatMap { it.methodCsv })
    exceptorCfg.set(base.flatMap { it.exceptorCfg })
    recompMcJar.set(base.flatMap { it.recompMcJar })
    extraSrgEntries.set(base.flatMap { it.extraSrgEntries })
    extraSrgFiles.from(base.map { it.extraSrgFiles })
    referenceClasspath.from(portProbe.compileClasspath, portProbe.output)
}

extensions.configure<com.diffplug.gradle.spotless.SpotlessExtension> {
    java {
        target("src/*/java/**/*.java", "port-probe/src/*/java/**/*.java", "web-account-common/src/*/java/**/*.java", "ae-chinese-numbers/src/*/java/**/*.java")
    }
}
