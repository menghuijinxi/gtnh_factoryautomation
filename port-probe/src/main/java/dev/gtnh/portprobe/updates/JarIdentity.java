package dev.gtnh.portprobe.updates;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Opcodes;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Reads identities without loading or executing code from a JAR. */
public final class JarIdentity {

    private JarIdentity() {}

    public static Map<String, String> read(Path path) throws IOException {
        final Map<String, String> ids = new TreeMap<>();
        try (JarFile jar = new JarFile(path.toFile())) {
            ZipEntry info = jar.getEntry("mcmod.info");
            if (info != null) {
                try (InputStream input = jar.getInputStream(info)) {
                    JsonElement root = new JsonParser().parse(new String(bytes(input, 1024 * 1024), "UTF-8"));
                    JsonElement list = root.isJsonObject() ? root.getAsJsonObject()
                        .get("modList") : root;
                    if (list != null && list.isJsonArray()) for (JsonElement entry : list.getAsJsonArray()) {
                        JsonObject mod = entry.getAsJsonObject();
                        if (mod.has("modid")) ids.put(
                            mod.get("modid")
                                .getAsString(),
                            mod.has("version") ? mod.get("version")
                                .getAsString() : "");
                    }
                } catch (RuntimeException ignored) {
                    // Some legacy metadata is malformed; the annotation pass remains available.
                }
            }
            if (ids.isEmpty()) {
                java.util.Enumeration<java.util.jar.JarEntry> entries = jar.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    if (!entry.getName()
                        .endsWith(".class") || entry.getName()
                            .startsWith("META-INF/"))
                        continue;
                    try (InputStream input = jar.getInputStream(entry)) {
                        new ClassReader(bytes(input, 8 * 1024 * 1024)).accept(new ClassVisitor(Opcodes.ASM5) {

                            @Override
                            public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                                if (!"Lcpw/mods/fml/common/Mod;".equals(descriptor)) return null;
                                return new AnnotationVisitor(Opcodes.ASM5) {

                                    private String id;
                                    private String version = "";

                                    @Override
                                    public void visit(String name, Object value) {
                                        if ("modid".equals(name)) id = String.valueOf(value);
                                        if ("version".equals(name)) version = String.valueOf(value);
                                    }

                                    @Override
                                    public void visitEnd() {
                                        if (id != null) ids.put(id, version);
                                    }
                                };
                            }
                        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                    } catch (IllegalArgumentException ignored) {
                        // New class formats are allowed in non-mod helper classes.
                    }
                }
            }
            if (ids.isEmpty() && jar.getManifest() != null) {
                for (String attribute : new String[] { "FMLCorePlugin", "TweakClass" }) {
                    String value = jar.getManifest()
                        .getMainAttributes()
                        .getValue(attribute);
                    if (value != null) ids.put("jar:" + attribute + ":" + value, "");
                }
            }
        }
        ids.values()
            .removeAll(Collections.singleton(null));
        return ids;
    }

    private static byte[] bytes(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) >= 0) {
            if (output.size() + count > limit) throw new IOException("JAR metadata exceeds limit");
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }
}
