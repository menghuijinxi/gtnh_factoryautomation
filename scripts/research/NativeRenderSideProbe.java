import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.jar.JarFile;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import cpw.mods.fml.common.asm.transformers.SideTransformer;
import cpw.mods.fml.relauncher.FMLLaunchHandler;
import cpw.mods.fml.relauncher.Side;

/**
 * Executes Forge's real side transformer against installed JAR bytes, without loading mod classes.
 * This is a class-loading experiment, not a running dedicated server or a rendering test.
 * Usage: java -cp FORGE_AND_ASM_CLASSPATH NativeRenderSideProbe.java OUTPUT_DIR SERVER|CLIENT JAR...
 */
public final class NativeRenderSideProbe {

    public static void main(String[] args) throws Exception {
        if (args.length < 3) throw new IllegalArgumentException("OUTPUT_DIR SERVER|CLIENT JAR...");
        Path output = Paths.get(args[0]);
        Side side = Side.valueOf(args[1]);
        Files.createDirectories(output);

        // Establish the side before SideTransformer's static initializer queries it.
        // No mod, game bootstrap, server properties, or save is initialized by this probe.
        Field sideField = FMLLaunchHandler.class.getDeclaredField("side");
        sideField.setAccessible(true);
        sideField.set(null, side);
        SideTransformer transformer = new SideTransformer();
        List<String> details = new ArrayList<>();
        details.add("jar,class,kind,member,descriptor,result");
        List<String> summary = new ArrayList<>();
        summary.add("jar,side,classes,blocked_classes,removed_fields,removed_methods");

        for (int i = 2; i < args.length; i++) {
            Path path = Paths.get(args[i]);
            String jar = path.getFileName().toString();
            int classes = 0, blocked = 0, fields = 0, methods = 0, shown = 0;
            // GTNH JARs can contain Java 8 and Java 17 copies of the same class.
            // Use the actual Java 25 runtime view rather than counting both copies.
            try (JarFile archive = new JarFile(path.toFile(), false, ZipFile.OPEN_READ, Runtime.version())) {
                Enumeration<? extends ZipEntry> entries = Collections.enumeration(archive.versionedStream().toList());
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    if (!entry.getName().endsWith(".class")) continue;
                    byte[] bytes;
                    try (InputStream stream = archive.getInputStream(entry)) {
                        bytes = stream.readAllBytes();
                    }
                    ClassNode before = parse(bytes);
                    String className = before.name.replace('/', '.');
                    classes++;
                    byte[] result;
                    try {
                        result = transformer.transform(className, className, bytes);
                    } catch (RuntimeException invalidSide) {
                        if (!invalidSide.getMessage().contains("for invalid side")) throw invalidSide;
                        blocked++;
                        details.add(csv(jar, className, "class", "", "", "blocked"));
                        continue;
                    }
                    ClassNode after = parse(result);
                    Set<String> retainedFields = new HashSet<>();
                    for (FieldNode f : after.fields) retainedFields.add(f.name + f.desc);
                    for (FieldNode f : before.fields) {
                        if (!retainedFields.contains(f.name + f.desc)) {
                            fields++;
                            details.add(csv(jar, className, "field", f.name, f.desc, "removed"));
                        }
                    }
                    Set<String> retainedMethods = new HashSet<>();
                    for (MethodNode m : after.methods) retainedMethods.add(m.name + m.desc);
                    for (MethodNode m : before.methods) {
                        if (!retainedMethods.contains(m.name + m.desc)) {
                            methods++;
                            details.add(csv(jar, className, "method", m.name, m.desc, "removed"));
                            if (shown < 8 && (m.name.toLowerCase().matches(".*(icon|render|color|texture).*"))) {
                                System.out.println(side + " removes " + className + "." + m.name + m.desc);
                                shown++;
                            }
                        }
                    }
                }
            }
            String row = csv(jar, side.name(), "" + classes, "" + blocked, "" + fields, "" + methods);
            summary.add(row);
            System.out.println(row);
        }
        Files.write(output.resolve(side + "-summary.csv"), summary, StandardCharsets.UTF_8);
        Files.write(output.resolve(side + "-members.csv"), details, StandardCharsets.UTF_8);
    }

    private static ClassNode parse(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return node;
    }

    private static String csv(String... values) {
        StringBuilder row = new StringBuilder();
        for (String value : values) {
            if (row.length() != 0) row.append(',');
            row.append('"').append(value.replace("\"", "\"\"")).append('"');
        }
        return row.toString();
    }
}
