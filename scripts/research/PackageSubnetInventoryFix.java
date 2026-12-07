import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Opcodes;

/** Replaces only the repaired subnet or sidebar classes in the retained GTNH 2.9.2 release. */
public final class PackageSubnetInventoryFix {

    private static final String VERSION = "0.9.84-subnet-inventory-fix.1-gtnh292.1";
    private static final String BASE_SHA256 = "aa223dfa49f0d5d6e78e9ec7982324cf3b2b5d08abcbd2f2595df5eb8ebd9923";
    private static final String SIDEBAR_VERSION = "0.9.85-subnet-sidebar.1-gtnh292.1";
    private static final String SIDEBAR_BASE_SHA256 = "ee616130f787d88dc9f52b45feea4a3c225f7c28c33667e7b6c711523bb8ec51";
    private static final String PREFIX = "dev/gtnh/factoryautomation/";
    private static final String MONITOR = PREFIX + "ae/terminal/TerminalSubnetMonitor.class";
    private static final String MIXIN = PREFIX + "mixin/MixinFactoryTerminalSubnetView";
    private static final String REFMAP = "mixins.factoryautomation.refmap.json";
    private static final String FACTORY = PREFIX + "FactoryAutomation.class";
    private static final String TAGS = PREFIX + "Tags.class";
    private static final String METADATA = "mcmod.info";
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private PackageSubnetInventoryFix() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 3 && !(args.length == 4 && "--sidebar".equals(args[3])))
            throw new IllegalArgumentException("Expected base JAR, reobfuscated feature JAR, output JAR, optional --sidebar");
        boolean sidebar = args.length == 4;
        String version = sidebar ? SIDEBAR_VERSION : VERSION;
        String expectedHash = sidebar ? SIDEBAR_BASE_SHA256 : BASE_SHA256;
        Path basePath = Path.of(args[0]).toAbsolutePath().normalize();
        Path featurePath = Path.of(args[1]).toAbsolutePath().normalize();
        Path outputPath = Path.of(args[2]).toAbsolutePath().normalize();
        Path manifestPath = outputPath.resolveSibling(outputPath.getFileName() + ".manifest.json");
        require(!Files.exists(outputPath) && !Files.exists(manifestPath), "Output or manifest already exists");
        require(!outputPath.equals(basePath) && !outputPath.equals(featurePath), "Output must be a new file");
        require(expectedHash.equals(sha256(Files.readAllBytes(basePath))), "Base JAR SHA256 mismatch");
        Map<String, StoredEntry> base = readJar(basePath);
        Map<String, StoredEntry> feature = readJar(featurePath);
        Map<String, byte[]> replacements = new LinkedHashMap<>();
        String[] repairedClasses = sidebar
            ? new String[] { PREFIX + "client/TerminalPanel.class", PREFIX + "mixin/MixinFactoryTerminalLayout.class" }
            : new String[] { MONITOR, MIXIN + ".class" };
        for (String name : repairedClasses) {
            required(base, name);
            byte[] bytes = required(feature, name).bytes;
            validateClass(name, bytes);
            replacements.put(name, bytes);
        }
        if (!sidebar) replacements.put(REFMAP, mergeRefmap(required(base, REFMAP).bytes, required(feature, REFMAP).bytes));
        replacements.put(FACTORY, patchFactory(required(base, FACTORY).bytes, version));
        replacements.put(TAGS, patchTags(required(base, TAGS).bytes, version));
        replacements.put(METADATA, patchMetadata(required(base, METADATA).bytes, version));
        for (Map.Entry<String, byte[]> replacement : replacements.entrySet()) {
            require(!Arrays.equals(required(base, replacement.getKey()).bytes, replacement.getValue()),
                "Expected a repaired or updated entry: " + replacement.getKey());
        }
        Files.createDirectories(outputPath.getParent());
        Path temporary = outputPath.resolveSibling(outputPath.getFileName() + ".tmp-" + UUID.randomUUID());
        try {
            writeJar(temporary, base, replacements);
            Map<String, StoredEntry> output = readJar(temporary);
            JsonObject report = validateOutput(base, output, replacements.keySet());
            report.addProperty("version", version);
            report.addProperty("baseJar", basePath.toString());
            report.addProperty("baseSha256", expectedHash);
            report.addProperty("featureJar", featurePath.toString());
            report.addProperty("featureSha256", sha256(Files.readAllBytes(featurePath)));
            report.addProperty("outputJar", outputPath.toString());
            report.addProperty("outputSha256", sha256(Files.readAllBytes(temporary)));
            report.addProperty("compilerRequirement", "Java 17; payload class major version 52");
            byte[] manifest = jsonBytes(report);
            // Moving without REPLACE_EXISTING prevents accidental replacement even if another process raced us.
            Files.move(temporary, outputPath);
            Files.write(manifestPath, manifest, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            System.out.println("Validated " + report.get("entryCount") + " retained entries; "
                + report.get("changedCount") + " changed, no added or removed entries.");
            System.out.println("SHA256 " + report.get("outputSha256").getAsString());
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static byte[] mergeRefmap(byte[] oldBytes, byte[] newBytes) {
        JsonObject original = parseObject(oldBytes);
        JsonObject updated = original.deepCopy();
        JsonObject feature = parseObject(newBytes);
        for (String location : new String[] { "mappings", "searge" }) {
            JsonObject destination = refmapSection(updated, location);
            JsonObject additions = refmapSection(feature, location);
            JsonElement addition = additions.get(MIXIN);
            require(addition != null && addition.isJsonObject(), "Feature refmap lacks subnet mixin in " + location);
            JsonObject mapping = addition.getAsJsonObject();
            require(mapping.has("detectAndSendChanges")
                && mapping.get("detectAndSendChanges").getAsString().contains("func_75142_b()V"),
                "Feature refmap lacks runtime tick mapping in " + location);
            destination.add(MIXIN, addition.deepCopy());
            JsonObject expected = refmapSection(original, location).deepCopy();
            expected.add(MIXIN, addition.deepCopy());
            require(expected.equals(destination), "Unrelated refmap entries changed");
        }
        JsonObject preserved = updated.deepCopy();
        for (String location : new String[] { "mappings", "searge" }) {
            JsonObject section = refmapSection(preserved, location);
            JsonElement old = refmapSection(original, location).get(MIXIN);
            if (old == null) section.remove(MIXIN);
            else section.add(MIXIN, old.deepCopy());
        }
        require(original.equals(preserved), "Unrelated refmap contents changed");
        require(refmapSection(updated, "mappings").get(MIXIN).equals(refmapSection(updated, "searge").get(MIXIN)),
            "Default and searge subnet mappings differ");
        return jsonBytes(updated);
    }

    private static JsonObject refmapSection(JsonObject root, String location) {
        return "mappings".equals(location) ? root.getAsJsonObject("mappings")
            : root.getAsJsonObject("data").getAsJsonObject("searge");
    }

    private static byte[] patchMetadata(byte[] input, String version) {
        JsonObject metadata = parseObject(input);
        int updated = 0;
        for (JsonElement value : metadata.getAsJsonArray("modList")) {
            JsonObject mod = value.getAsJsonObject();
            if ("factoryautomation".equals(mod.get("modid").getAsString())) {
                mod.addProperty("version", version);
                updated++;
            }
        }
        require(updated == 1, "Expected one factoryautomation mcmod.info entry");
        return jsonBytes(metadata);
    }

    private static byte[] patchFactory(byte[] input, String version) {
        ClassReader reader = new ClassReader(input);
        ClassWriter writer = new ClassWriter(reader, 0);
        int[] updated = { 0 };
        reader.accept(new ClassVisitor(Opcodes.ASM5, writer) {
            @Override
            public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                AnnotationVisitor parent = super.visitAnnotation(descriptor, visible);
                if (!"Lcpw/mods/fml/common/Mod;".equals(descriptor)) return parent;
                return new AnnotationVisitor(Opcodes.ASM5, parent) {
                    @Override
                    public void visit(String name, Object value) {
                        if ("version".equals(name)) {
                            updated[0]++;
                            value = version;
                        }
                        super.visit(name, value);
                    }
                };
            }
        }, 0);
        require(updated[0] == 1, "Expected one @Mod version attribute");
        return writer.toByteArray();
    }

    private static byte[] patchTags(byte[] input, String version) {
        ClassReader reader = new ClassReader(input);
        ClassWriter writer = new ClassWriter(reader, 0);
        int[] updated = { 0 };
        reader.accept(new ClassVisitor(Opcodes.ASM5, writer) {
            @Override
            public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
                if ("VERSION".equals(name) && "Ljava/lang/String;".equals(descriptor)) {
                    updated[0]++;
                    value = version;
                }
                return super.visitField(access, name, descriptor, signature, value);
            }
        }, 0);
        require(updated[0] == 1, "Expected one Tags.VERSION constant");
        return writer.toByteArray();
    }

    private static Map<String, StoredEntry> readJar(Path path) throws IOException {
        Map<String, StoredEntry> result = new LinkedHashMap<>();
        try (ZipFile zip = new ZipFile(path.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                byte[] bytes;
                try (InputStream stream = zip.getInputStream(entry)) {
                    bytes = stream.readAllBytes();
                }
                require(result.put(entry.getName(), new StoredEntry(new ZipEntry(entry), bytes)) == null,
                    "Duplicate JAR entry: " + entry.getName());
            }
        }
        return result;
    }

    private static void writeJar(Path path, Map<String, StoredEntry> base, Map<String, byte[]> replacements)
        throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(path, StandardOpenOption.CREATE_NEW))) {
            zip.setLevel(9);
            for (Map.Entry<String, StoredEntry> item : base.entrySet()) {
                StoredEntry original = item.getValue();
                byte[] bytes = replacements.getOrDefault(item.getKey(), original.bytes);
                ZipEntry entry = new ZipEntry(original.metadata);
                // Recompression can change the compressed length, even for entries whose content is retained.
                entry.setCompressedSize(-1);
                if (entry.getMethod() == ZipEntry.STORED) {
                    CRC32 crc = new CRC32();
                    crc.update(bytes);
                    entry.setSize(bytes.length);
                    entry.setCompressedSize(bytes.length);
                    entry.setCrc(crc.getValue());
                }
                zip.putNextEntry(entry);
                zip.write(bytes);
                zip.closeEntry();
            }
        }
    }

    private static JsonObject validateOutput(Map<String, StoredEntry> base, Map<String, StoredEntry> output,
        Set<String> expectedChanges) throws Exception {
        require(base.keySet().equals(output.keySet()), "Added or removed JAR entries");
        JsonArray changed = new JsonArray();
        int unchanged = 0;
        int classes = 0;
        for (Map.Entry<String, StoredEntry> item : base.entrySet()) {
            String name = item.getKey();
            byte[] oldBytes = item.getValue().bytes;
            byte[] newBytes = required(output, name).bytes;
            if (name.endsWith(".class")) {
                validateClass(name, newBytes);
                classes++;
            }
            boolean differs = !Arrays.equals(oldBytes, newBytes);
            require(differs == expectedChanges.contains(name), "Unexpected changed/unchanged entry: " + name);
            if (!differs) {
                unchanged++;
                continue;
            }
            JsonObject change = new JsonObject();
            change.addProperty("entry", name);
            change.addProperty("beforeBytes", oldBytes.length);
            change.addProperty("afterBytes", newBytes.length);
            change.addProperty("beforeSha256", sha256(oldBytes));
            change.addProperty("afterSha256", sha256(newBytes));
            change.addProperty("reason", name.equals(PREFIX + "client/TerminalPanel.class") ? "move subnet selector below the left toolbar"
                : name.equals(PREFIX + "mixin/MixinFactoryTerminalLayout.class") ? "restore search width and finalize sidebar layout"
                : name.equals(MONITOR) ? "repair scoped inventory and viewer notifications"
                : name.equals(MIXIN + ".class") ? "redirect constructor and runtime tick to the same view monitor"
                : name.equals(REFMAP) ? "merge only subnet mixin runtime mapping" : "release version metadata");
            changed.add(change);
        }
        require(changed.size() == expectedChanges.size(), "Not all expected changes were present");
        JsonObject report = new JsonObject();
        report.addProperty("entryCount", output.size());
        report.addProperty("unchangedCount", unchanged);
        report.addProperty("changedCount", changed.size());
        report.addProperty("addedCount", 0);
        report.addProperty("removedCount", 0);
        report.addProperty("validatedClassCount", classes);
        report.addProperty("classMajorVersion", 52);
        report.add("changes", changed);
        return report;
    }

    private static void validateClass(String name, byte[] bytes) {
        require(bytes.length >= 8 && new ClassReader(bytes).getClassName().equals(name.substring(0, name.length() - 6)),
            "Incorrect class entry: " + name);
        int major = ((bytes[6] & 255) << 8) | (bytes[7] & 255);
        require(major == 52, "Expected Java 8 class version 52: " + name + " has " + major);
    }

    private static StoredEntry required(Map<String, StoredEntry> entries, String name) {
        StoredEntry entry = entries.get(name);
        require(entry != null, "Missing JAR entry: " + name);
        return entry;
    }

    private static JsonObject parseObject(byte[] bytes) {
        return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static byte[] jsonBytes(JsonObject value) {
        return (JSON.toJson(value) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    private static String sha256(byte[] bytes) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder result = new StringBuilder();
        for (byte value : digest) result.append(String.format("%02x", value & 255));
        return result.toString();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static final class StoredEntry {
        private final ZipEntry metadata;
        private final byte[] bytes;

        private StoredEntry(ZipEntry metadata, byte[] bytes) {
            this.metadata = metadata;
            this.bytes = bytes;
        }
    }
}
