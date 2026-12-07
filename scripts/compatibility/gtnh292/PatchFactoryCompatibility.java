import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.jar.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Reproducible, input-pinned compatibility patch retaining the newer installed mod. */
public final class PatchFactoryCompatibility {
    static final String BASE = "dev/gtnh/factoryautomation/";
    static final String VERSION = "0.9.81-naquadah-fuel.1-gtnh292.1";
    static int dependencies, versions, obsoleteMethods, migrations;
    static final Set<String> changed = new TreeSet<>();
    static byte[] patch(String name, byte[] data) {
        if (name.equals("mcmod.info")) {
            String text = new String(data, StandardCharsets.UTF_8);
            if (!text.contains("\"version\": \"0.9.81-naquadah-fuel.1\"")) throw new IllegalStateException("Unexpected mod version metadata");
            return text.replace("\"version\": \"0.9.81-naquadah-fuel.1\"", "\"version\": \"" + VERSION + "\"").getBytes(StandardCharsets.UTF_8);
        }
        if (!name.equals(BASE + "FactoryAutomation.class") && !name.equals(BASE + "Tags.class")
                && !name.equals(BASE + "blueprint/BlueprintBartWorks.class")
                && !name.equals(BASE + "blueprint/BlueprintData$Cell.class")) return data;
        ClassNode node = new ClassNode();
        new ClassReader(data).accept(node, 0);
        if (node.name.equals(BASE + "FactoryAutomation")) {
            for (AnnotationNode annotation : node.visibleAnnotations) {
                if (!annotation.desc.equals("Lcpw/mods/fml/common/Mod;")) continue;
                for (int i = 0; i < annotation.values.size(); i += 2) {
                    String key = (String) annotation.values.get(i);
                    String value = String.valueOf(annotation.values.get(i + 1));
                    if (key.equals("dependencies")) {
                        if (!value.contains("gregtech@[5.09.54.183,5.09.54.265]")
                            || !value.contains("appliedenergistics2@[rv3-beta-1073-GTNH,rv3-beta-1095-GTNH]")
                            || !value.contains("ae2fc@[1.5.110-gtnh,1.5.116-gtnh]")) throw new IllegalStateException("Unexpected dependency baseline");
                        annotation.values.set(i + 1, value
                            .replace("gregtech@[5.09.54.183,5.09.54.265]", "gregtech@[5.09.54.277]")
                            .replace("appliedenergistics2@[rv3-beta-1073-GTNH,rv3-beta-1095-GTNH]", "appliedenergistics2@[rv3-beta-1104-GTNH]")
                            .replace("ae2fc@[1.5.110-gtnh,1.5.116-gtnh]", "ae2fc@[1.6.0-gtnh]"));
                        dependencies++;
                    }
                    if (key.equals("version")) { annotation.values.set(i + 1, VERSION); versions++; }
                }
            }
        }
        if (node.name.equals(BASE + "Tags")) {
            for (FieldNode field : node.fields) if (field.name.equals("VERSION")) { field.value = VERSION; versions++; }
        }
        if (node.name.equals(BASE + "blueprint/BlueprintData$Cell")) {
            for (MethodNode method : node.methods) {
                if (!method.name.equals("<init>")) continue;
                if (!method.desc.equals("(L" + BASE + "upgrade/BlockPos;Ljava/lang/String;ILnet/minecraft/item/ItemStack;Lnet/minecraft/nbt/NBTTagCompound;)V"))
                    throw new IllegalStateException("Unexpected blueprint cell constructor");
                for (AbstractInsnNode instruction : method.instructions.toArray()) {
                    if (instruction.getOpcode() != Opcodes.RETURN) continue;
                    InsnList migration = new InsnList();
                    migration.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    for (String[] field : new String[][] {{"block", "Ljava/lang/String;"}, {"meta", "I"},
                            {"material", "Lnet/minecraft/item/ItemStack;"}, {"settings", "Lnet/minecraft/nbt/NBTTagCompound;"}}) {
                        migration.add(new VarInsnNode(Opcodes.ALOAD, 0));
                        migration.add(new FieldInsnNode(Opcodes.GETFIELD, node.name, field[0], field[1]));
                    }
                    migration.add(new MethodInsnNode(Opcodes.INVOKESTATIC, BASE + "compat/Gtnh292BlueprintMetadata", "migrate",
                        "(Ljava/lang/String;ILjava/lang/Object;Ljava/lang/Object;)I", false));
                    migration.add(new FieldInsnNode(Opcodes.PUTFIELD, node.name, "meta", "I"));
                    method.instructions.insertBefore(instruction, migration);
                    method.maxStack = Math.max(method.maxStack, 6);
                    migrations++;
                }
            }
        }
        if (node.name.equals(BASE + "blueprint/BlueprintBartWorks")) {
            for (MethodNode method : node.methods) {
                // GT 277 stores casing materials in 16-bit block metadata and
                // removed these TileEntity types. The existing generic blueprint
                // path handles tileless blocks, including 16-bit metadata.
                // Keep legacy config decoding, but never touch removed classes.
                if (!Set.of("supports", "capture", "apply", "verify").contains(method.name)) continue;
                method.instructions.clear();
                method.tryCatchBlocks.clear();
                if (method.localVariables != null) method.localVariables.clear();
                if (method.name.equals("supports")) {
                    method.instructions.add(new InsnNode(Opcodes.ICONST_0));
                    method.instructions.add(new InsnNode(Opcodes.IRETURN));
                } else {
                    method.instructions.add(new LdcInsnNode("tile"));
                    method.instructions.add(new InsnNode(Opcodes.ICONST_0));
                    method.instructions.add(new TypeInsnNode(Opcodes.ANEWARRAY, "java/lang/Object"));
                    method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, BASE + "blueprint/BlueprintFailure", "unsupported",
                        "(Ljava/lang/String;[Ljava/lang/Object;)L" + BASE + "blueprint/BlueprintFailure;", false));
                    method.instructions.add(new InsnNode(Opcodes.ATHROW));
                }
                method.maxStack = 2;
                obsoleteMethods++;
            }
        }
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }
    static String digest(Path file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
    }
    public static void main(String[] args) throws Exception {
        Path original = Path.of(args[0]), output = Path.of(args[1]);
        String inputHash = digest(original);
        if (args.length < 3 || !inputHash.equalsIgnoreCase(args[2])) throw new IllegalStateException("Original JAR SHA-256 mismatch");
        if (Files.exists(output)) throw new IllegalStateException("Output already exists");
        Files.createDirectories(output.getParent());
        try (ZipFile input = new ZipFile(original.toFile()); ZipOutputStream target = new ZipOutputStream(Files.newOutputStream(output))) {
            for (ZipEntry entry : Collections.list(input.entries())) {
                if (entry.getName().matches("(?i)META-INF/[^/]+\\.(SF|RSA|DSA|EC)")) throw new IllegalStateException("Signed input requires a different process");
                byte[] data = input.getInputStream(entry).readAllBytes();
                byte[] result = patch(entry.getName(), data);
                if (!Arrays.equals(data, result)) changed.add(entry.getName());
                ZipEntry copy = new ZipEntry(entry.getName());
                copy.setTime(entry.getTime());
                target.putNextEntry(copy);
                target.write(result);
                target.closeEntry();
            }
            String helper = BASE + "compat/Gtnh292BlueprintMetadata.class";
            byte[] helperBytes = Files.readAllBytes(Path.of(args[3]).resolve(helper));
            ZipEntry helperEntry = new ZipEntry(helper);
            helperEntry.setTime(315532800000L);
            target.putNextEntry(helperEntry);
            target.write(helperBytes);
            target.closeEntry();
            changed.add(helper);
        }
        if (dependencies != 1 || versions != 2 || obsoleteMethods != 4 || migrations != 1 || changed.size() != 6) throw new IllegalStateException("Unexpected patch scope");
        try (ZipFile before = new ZipFile(original.toFile()); ZipFile after = new ZipFile(output.toFile())) {
            if (before.size() + 1 != after.size()) throw new IllegalStateException("Unexpected archive structure");
            for (ZipEntry entry : Collections.list(before.entries())) {
                byte[] a = before.getInputStream(entry).readAllBytes(), b = after.getInputStream(after.getEntry(entry.getName())).readAllBytes();
                if (!changed.contains(entry.getName()) && !Arrays.equals(a, b)) throw new IllegalStateException("Unexpected modified entry " + entry.getName());
            }
        }
        List<String> report = new ArrayList<>(List.of("Original SHA-256: " + inputHash, "Patched SHA-256: " + digest(output), "Version: " + VERSION, "Changed entries:"));
        report.addAll(changed);
        Files.write(output.resolveSibling("patch-manifest.txt"), report);
        report.forEach(System.out::println);
    }
}
