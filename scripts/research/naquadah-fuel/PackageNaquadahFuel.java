import org.objectweb.asm.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;

/** Replace only the recovered recipe class and release identifiers in the newer runtime JAR. */
public final class PackageNaquadahFuel {
    private static final String BASE = "dev/gtnh/factoryautomation/";
    private static final String OLD = "0.9.81-naquadah-fuel.1-gtnh292.1";
    private static final String VERSION = "0.9.82-naquadah-distortion.1-gtnh292.1";
    private static final String RECIPE = BASE + "compat/NaquadahFuelRecipes.class";
    private static int hooks, versions;

    private static byte[] version(byte[] bytes) {
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(0);
        reader.accept(
                new ClassVisitor(Opcodes.ASM9, writer) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                        AnnotationVisitor next = super.visitAnnotation(descriptor, visible);
                        return new AnnotationVisitor(Opcodes.ASM9, next) {
                            @Override
                            public void visit(String name, Object value) {
                                if ("version".equals(name) && OLD.equals(value)) {
                                    value = VERSION;
                                    versions++;
                                }
                                super.visit(name, value);
                            }
                        };
                    }

                    @Override
                    public FieldVisitor visitField(
                            int access,
                            String name,
                            String descriptor,
                            String signature,
                            Object value) {
                        if ("VERSION".equals(name) && OLD.equals(value)) {
                            value = VERSION;
                            versions++;
                        }
                        return super.visitField(access, name, descriptor, signature, value);
                    }

                    @Override
                    public MethodVisitor visitMethod(
                            int access,
                            String name,
                            String descriptor,
                            String signature,
                            String[] exceptions) {
                        return new MethodVisitor(
                                Opcodes.ASM9,
                                super.visitMethod(
                                        access, name, descriptor, signature, exceptions)) {
                            @Override
                            public void visitMethodInsn(
                                    int opcode,
                                    String owner,
                                    String name,
                                    String descriptor,
                                    boolean itf) {
                                if (owner.equals(BASE + "compat/NaquadahFuelRecipes")
                                        && name.equals("register")) hooks++;
                                super.visitMethodInsn(opcode, owner, name, descriptor, itf);
                            }
                        };
                    }
                },
                0);
        return writer.toByteArray();
    }

    private static String sha(Path path) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path));
        StringBuilder result = new StringBuilder();
        for (byte value : digest) result.append(String.format("%02x", value & 255));
        return result.toString();
    }

    public static void main(String[] args) throws Exception {
        Path input = Paths.get(args[0]), output = Paths.get(args[1]), classes = Paths.get(args[2]);
        if (Files.exists(output)) throw new IllegalArgumentException("Output already exists");
        String hash = sha(input);
        if (!hash.equals(args[3]))
            throw new IllegalArgumentException("Input hash differs from requested baseline");
        Set<String> changed = new TreeSet<>();
        try (ZipFile source = new ZipFile(input.toFile());
                ZipOutputStream target = new ZipOutputStream(Files.newOutputStream(output))) {
            for (ZipEntry entry : Collections.list(source.entries())) {
                byte[] original = source.getInputStream(entry).readAllBytes(), result = original;
                String name = entry.getName();
                if (name.equals(RECIPE)) result = Files.readAllBytes(classes.resolve(RECIPE));
                if (name.equals(BASE + "FactoryAutomation.class")
                        || name.equals(BASE + "Tags.class")) result = version(result);
                if (name.equals("mcmod.info")) {
                    String text = new String(result, StandardCharsets.UTF_8);
                    if (!text.contains(OLD))
                        throw new IllegalArgumentException("Unexpected release metadata");
                    result = text.replace(OLD, VERSION).getBytes(StandardCharsets.UTF_8);
                }
                if (!Arrays.equals(original, result)) changed.add(name);
                ZipEntry added = new ZipEntry(name);
                added.setTime(315532800000L);
                target.putNextEntry(added);
                target.write(result);
                target.closeEntry();
            }
        }
        if (hooks != 1 || versions != 2 || changed.size() != 4 || !changed.contains(RECIPE))
            throw new IllegalStateException("Unexpected patch scope: " + changed);
        try (ZipFile before = new ZipFile(input.toFile());
                ZipFile after = new ZipFile(output.toFile())) {
            if (before.size() != after.size())
                throw new IllegalStateException("Entry count changed");
            for (ZipEntry entry : Collections.list(before.entries())) {
                if (!changed.contains(entry.getName())
                        && !Arrays.equals(
                                before.getInputStream(entry).readAllBytes(),
                                after.getInputStream(after.getEntry(entry.getName()))
                                        .readAllBytes()))
                    throw new IllegalStateException("Unrelated entry modified: " + entry.getName());
            }
        }
        List<String> report = new ArrayList<>();
        report.add("Input SHA-256: " + hash);
        report.add("Output SHA-256: " + sha(output));
        report.add("Version: " + VERSION);
        report.add("Changed entries (all other entries byte-for-byte unchanged):");
        report.addAll(changed);
        Files.write(output.resolveSibling("patch-manifest.txt"), report, StandardCharsets.UTF_8);
        report.forEach(System.out::println);
    }
}
