package dev.gtnh.portprobe;

import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import net.minecraftforge.common.config.Configuration;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.ModContainer;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartedEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;
import cpw.mods.fml.relauncher.CoreModManager;
import dev.gtnh.portprobe.auth.WebAuth;
import dev.gtnh.portprobe.cert.CertificateManager;
import dev.gtnh.portprobe.updates.JarIdentity;
import dev.gtnh.portprobe.updates.UpdateRepository;

@Mod(
    modid = "singleporthttpprobe",
    name = "Single Port HTTP Probe",
    version = ProbeSettings.VERSION,
    acceptedMinecraftVersions = "[1.7.10]",
    dependencies = "after:gregtech;after:serverutilities",
    acceptableRemoteVersions = "*")
public final class ProbeMod {

    private Path game;
    private Set<String> excludedIds;
    private String[] excludedPrefixes;
    private CertificateManager certificates;
    private WebAuth webAuth;

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        if (!FMLCommonHandler.instance()
            .getSide()
            .isServer()) return;
        dev.gtnh.portprobe.api.web.WebPlatform.attach();
        dev.gtnh.portprobe.api.web.WebRecipes.vanilla();
        if (Loader.isModLoaded("Thaumcraft")) dev.gtnh.portprobe.catalog.ArcaneRecipes.register();
        if (Loader.isModLoaded("gregtech")) {
            dev.gtnh.portprobe.catalog.GregTechRecipes.register();
            dev.gtnh.portprobe.machines.GregTechWebMachines.register();
        }
        if (Loader.isModLoaded("serverutilities")) {
            dev.gtnh.portprobe.teams.ServerUtilitiesTeams provider = new dev.gtnh.portprobe.teams.ServerUtilitiesTeams();
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(provider);
            dev.gtnh.portprobe.api.web.WebPlatform.registerTeams(provider);
        }
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        Configuration config = new Configuration(event.getSuggestedConfigurationFile());
        config.load();
        game = event.getModConfigurationDirectory()
            .getParentFile()
            .toPath()
            .toAbsolutePath()
            .normalize();
        ProbeSettings.enabled = config.getBoolean(
            "enabled",
            "general",
            true,
            "Serve read-only HTTP on the existing Minecraft TCP port. Restart required.");
        ProbeSettings.logRequests = config.getBoolean(
            "logRequests",
            "general",
            true,
            "Log HTTP detection and requests, at most once per second per log type.");
        ProbeSettings.presentationImageCacheMiB = config.getInt(
            "imageCacheMiB",
            "presentations",
            1024,
            16,
            65536,
            "PNG disk cache budget in MiB. Least recently used images are reclaimed and requested again on demand. "
                + "Names, descriptions and player preferences are retained. Restart required.");
        excludedIds = new HashSet<>(
            Arrays.asList(
                config.getStringList(
                    "excludeModIds",
                    "updates",
                    new String[] { "singleporthttpprobe", "journeymapserver", "jms" },
                    "Server-only or client-only identities excluded from common-mod sync. Versions remain automatic.")));
        excludedIds.add("singleporthttpprobe");
        excludedPrefixes = config.getStringList(
            "excludeFilePrefixes",
            "updates",
            new String[] { "journeymapserver", "journeymap-server", "angelica-", "journeymap-", "betterloadingscreen-",
                "bettercrashes-", "custommainmenu-", "mousetweaks-", "controlling-", "craftpresence-", "unilib-",
                "defaultserverlist-", "defaultworldgenerator-", "oauth-", "overloadedarmorbar-", "schematica-",
                "tcnodetracker-", "tic-tooltips-", "torohealth-", "tx-loader-", "txloader-", "betterachievements-",
                "duradisplay-", "beebetteratbees-", "defaultconfigs-", "gtnhcredits-", "simpleskinbackport-",
                "chromatictooltips-", "chromatictooltipscompat-", "extremesoundmuffler-" },
            "Case-insensitive filename prefixes for side-only files. Add exceptions for custom server-only mods.");
        ProbeSettings.downloadBytesPerSecond = config.getInt(
            "downloadBytesPerSecond",
            "updates",
            2097152,
            65536,
            16777216,
            "Per-download bandwidth limit; at most two update IO workers.");
        if (config.hasChanged()) config.save();
        configureTls(event);
    }

    private void configureTls(FMLPreInitializationEvent event) {
        Configuration config = new Configuration(
            new File(event.getModConfigurationDirectory(), "singleporthttpprobe-tls.cfg"));
        config.load();
        boolean enabled = config
            .getBoolean("enabled", "tls", false, "Enable HTTPS on the existing game port. Restart required.");
        String file = config.getString(
            "keyStoreFile",
            "tls",
            "config/singleporthttpprobe-tls.p12",
            "PKCS12 certificate and private key; path relative to the game directory, or an absolute path.");
        String password = config.getString(
            "keyStorePassword",
            "tls",
            "",
            "PKCS12 password. Keep this configuration private; do not place it in update files.");
        ProbeTls.clear();
        if (!enabled || !ProbeSettings.enabled
            || !FMLCommonHandler.instance()
                .getSide()
                .isServer()) {
            if (config.hasChanged()) config.save();
            return;
        }
        if (CertificateManager.enabled(config)) {
            try {
                certificates = CertificateManager.configure(config, game);
            } catch (Exception error) {
                ProbeSettings.LOG.error(
                    "ACME configuration could not be loaded ({})",
                    error.getClass()
                        .getSimpleName());
            }
            if (config.hasChanged()) config.save();
            return;
        }
        if (config.hasChanged()) config.save();
        char[] secret = password.toCharArray();
        try {
            ProbeTls.load(
                game.resolve(file)
                    .normalize(),
                secret);
            ProbeSettings.LOG
                .info("TLS 1.2 ready on the existing Minecraft TCP port. Certificate loaded from {}", file);
        } catch (Exception error) {
            ProbeSettings.LOG.error(
                "TLS certificate could not be loaded; HTTPS is unavailable. HTTP and Minecraft remain available.",
                error);
        } finally {
            Arrays.fill(secret, '\0');
        }
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        if (Loader.isModLoaded("gregtech")) dev.gtnh.portprobe.machines.GregTechWebMachines.clear();
        ProbeSettings.LOG.info(
            "Single Port HTTP Probe {}: enabled={}, HTTPS ready={}. Use the existing Minecraft TCP port for HTTP/HTTPS.",
            ProbeSettings.VERSION,
            ProbeSettings.enabled,
            ProbeTls.available());
    }

    @Mod.EventHandler
    public void serverStarted(FMLServerStartedEvent event) {
        if (!ProbeSettings.enabled || !FMLCommonHandler.instance()
            .getSide()
            .isServer()) return;
        if (certificates != null) certificates.start();
        try {
            // MCP/SRG reflection keeps this separate server jar independent of reobfuscation.
            Object world = invoke(
                FMLCommonHandler.instance()
                    .getMinecraftServerInstance(),
                "worldServerForDimension",
                "func_71218_a",
                new Class<?>[] { int.class },
                0);
            Object save = invoke(world, "getSaveHandler", "func_72860_G", new Class<?>[0]);
            File directory = (File) invoke(save, "getWorldDirectory", "func_75765_b", new Class<?>[0]);
            webAuth = WebAuth.configure(game, directory.toPath());
            dev.gtnh.portprobe.api.web.WebPresentation.start(game);
            dev.gtnh.portprobe.api.web.WebOrders.start(directory.toPath());
            dev.gtnh.portprobe.api.web.WebRecipes.start();
            // Native client presentations supply names, tooltips and icons; no server resource adapters run.
        } catch (Exception error) {
            ProbeSettings.LOG.error(
                "Local web accounts could not start; check singleporthttpprobe-auth.cfg and the save's account file. Existing accounts were not replaced.",
                error);
        }
        UpdateRepository.active = null;
        UpdateRepository.error = "snapshot_building";
        final Map<Path, Map<String, String>> sources = new HashMap<>();
        for (ModContainer mod : Loader.instance()
            .getActiveModList()) {
            if (mod.getSource() == null || !mod.getSource()
                .isFile()) continue;
            Path source = mod.getSource()
                .toPath()
                .toAbsolutePath()
                .normalize();
            if (!source.startsWith(game.resolve("mods"))) continue;
            sources.computeIfAbsent(source, ignored -> new java.util.TreeMap<>())
                .put(mod.getModId(), mod.getVersion());
        }
        final Set<String> coremods = new HashSet<>(CoreModManager.getLoadedCoremods());
        coremods.addAll(CoreModManager.getReparseableCoremods());
        UpdateRepository.IO.execute(() -> {
            try {
                for (String directory : new String[] { "mods", "mods/1.7.10" }) {
                    Path folder = game.resolve(directory);
                    if (!java.nio.file.Files.isDirectory(folder)) continue;
                    try (java.nio.file.DirectoryStream<Path> entries = java.nio.file.Files
                        .newDirectoryStream(folder, "*.jar")) {
                        for (Path entry : entries) if (coremods.contains(
                            entry.getFileName()
                                .toString())
                            && !sources.containsKey(entry)) sources.put(entry, JarIdentity.read(entry));
                    }
                }
                UpdateRepository repository = UpdateRepository
                    .create(game, sources, excludedIds, Arrays.asList(excludedPrefixes));
                UpdateRepository.active = repository;
                UpdateRepository.error = "";
                ProbeSettings.LOG
                    .info("Common-mod update snapshot ready. TRUSTED KEY FINGERPRINT: {}", repository.fingerprint);
            } catch (Exception error) {
                UpdateRepository.error = "snapshot_failed";
                ProbeSettings.LOG.error("Cannot publish common-mod update snapshot", error);
            }
        });
    }

    static Object invoke(Object target, String mcp, String srg, Class<?>[] types, Object... args) throws Exception {
        java.lang.reflect.Method method;
        try {
            method = target.getClass()
                .getMethod(mcp, types);
        } catch (NoSuchMethodException missing) {
            method = target.getClass()
                .getMethod(srg, types);
        }
        return method.invoke(target, args);
    }

    @Mod.EventHandler
    public void serverStopped(FMLServerStoppedEvent event) {
        if (Loader.isModLoaded("gregtech")) dev.gtnh.portprobe.machines.GregTechWebMachines.clear();
        dev.gtnh.portprobe.api.web.WebPresentation.stop();
        dev.gtnh.portprobe.api.web.WebOrders.close();
        if (webAuth != null) {
            webAuth.close();
            webAuth = null;
        }
        if (certificates != null) {
            certificates.close();
            certificates = null;
        }
        ProbeTls.clear();
        UpdateRepository.active = null;
        UpdateRepository.error = "server_stopped";
    }
}
