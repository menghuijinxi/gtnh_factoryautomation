import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Reads class files without loading mods or executing their initializers. */
public final class CompatibilityAudit {
    static final Map<String, ZipFile> owners = new HashMap<>();
    static final Map<String, ClassNode> classes = new HashMap<>();
    static final Set<String> refs = new TreeSet<>(), issues = new TreeSet<>(), deferred = new TreeSet<>();
    static final List<ZipFile> archives = new ArrayList<>();
    static boolean target(String name) {
        return name.startsWith("appeng/") || name.startsWith("gregtech/")
            || name.startsWith("com/glodblock/") || name.startsWith("com/gtnewhorizon/structurelib/")
            || name.startsWith("com/gtnewhorizon/gtnhlib/") || name.startsWith("com/gtnewhorizons/")
            || name.startsWith("goodgenerator/") || name.startsWith("bartworks/")
            || name.startsWith("tectech/") || name.startsWith("gtPlusPlus/")
            || name.startsWith("kubatech/") || name.startsWith("cropsnh/");
    }
    static void index(Path path) throws Exception {
        ZipFile zip = new ZipFile(path.toFile());
        archives.add(zip);
        for (ZipEntry entry : Collections.list(zip.entries())) {
            String name = entry.getName();
            if (name.endsWith(".class") && !name.startsWith("META-INF/")) {
                owners.putIfAbsent(name.substring(0, name.length() - 6), zip);
            }
        }
    }
    static ClassNode type(String name) throws Exception {
        if (classes.containsKey(name)) return classes.get(name);
        ZipFile zip = owners.get(name);
        InputStream resource = zip == null ? ClassLoader.getSystemResourceAsStream(name + ".class")
            : zip.getInputStream(zip.getEntry(name + ".class"));
        if (resource == null) return null;
        try (InputStream input = resource) {
            ClassNode node = new ClassNode();
            byte[] data = input.readAllBytes();
            // Only declarations are read from JDK 25; ASM 9.4 accepts its class
            // structures once the version is capped. No bytecode is rewritten.
            if (zip == null && (data[7] & 255) > 64) data[7] = 64;
            new ClassReader(data).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            classes.put(name, node);
            return node;
        }
    }
    static Integer member(String owner, String name, String desc, boolean method, Set<String> seen) throws Exception {
        if (owner == null || !seen.add(owner)) return null;
        ClassNode node = type(owner);
        if (node == null) return null;
        if (method) {
            for (MethodNode m : node.methods) if (m.name.equals(name) && m.desc.equals(desc)) return m.access;
        } else {
            for (FieldNode f : node.fields) if (f.name.equals(name) && f.desc.equals(desc)) return f.access;
        }
        if (name.equals("<init>")) return null;
        Integer found = member(node.superName, name, desc, method, seen);
        if (found != null) return found;
        for (String parent : node.interfaces) {
            found = member(parent, name, desc, method, seen);
            if (found != null) return found;
        }
        return null;
    }
    static void checkClass(String caller, String name) throws Exception {
        if (name == null) return;
        if (name.startsWith("[")) { descriptor(caller, name); return; }
        if (target(name)) {
            refs.add("CLASS " + name);
            if (type(name) == null) issues.add(caller + " -> missing class " + name);
        }
    }
    static void descriptor(String caller, String descriptor) throws Exception {
        if (descriptor == null) return;
        Type type = Type.getType(descriptor);
        if (type.getSort() == Type.METHOD) {
            descriptor(caller, type.getReturnType().getDescriptor());
            for (Type arg : type.getArgumentTypes()) descriptor(caller, arg.getDescriptor());
        } else if (type.getSort() == Type.ARRAY) descriptor(caller, type.getElementType().getDescriptor());
        else if (type.getSort() == Type.OBJECT) checkClass(caller, type.getInternalName());
    }
    static void checkMember(String caller, String owner, String name, String desc, boolean method, boolean isStatic) throws Exception {
        descriptor(caller, desc);
        if (!target(owner)) return;
        checkClass(caller, owner);
        refs.add((method ? "METHOD " : "FIELD ") + owner + "." + name + desc);
        Integer access = member(owner, name, desc, method, new HashSet<>());
        if (access == null && (name.startsWith("func_") || name.startsWith("field_"))) {
            deferred.add(caller + " -> Minecraft SRG member resolved by Forge: " + owner + "." + name + desc);
        }
        else if (access == null) issues.add(caller + " -> missing " + (method ? "method " : "field ") + owner + "." + name + desc);
        else if (((access & Opcodes.ACC_STATIC) != 0) != isStatic) issues.add(caller + " -> static mismatch " + owner + "." + name + desc);
    }
    static void constant(String caller, Object value) throws Exception {
        if (value instanceof Type t) descriptor(caller, t.getDescriptor());
        if (value instanceof Handle h) {
            boolean method = h.getTag() >= Opcodes.H_INVOKEVIRTUAL;
            boolean isStatic = h.getTag() == Opcodes.H_INVOKESTATIC || h.getTag() == Opcodes.H_GETSTATIC || h.getTag() == Opcodes.H_PUTSTATIC;
            checkMember(caller, h.getOwner(), h.getName(), h.getDesc(), method, isStatic);
        }
    }
    public static void main(String[] args) throws Exception {
        Path server = Path.of(args[0]), mod = Path.of(args[1]), output = Path.of(args[2]);
        try (var files = Files.walk(server.resolve("mods"))) {
            for (Path path : files.filter(p -> p.toString().endsWith(".jar")).sorted().toList()) index(path);
        }
        try (var files = Files.walk(server.resolve("libraries"))) {
            for (Path path : files.filter(p -> p.toString().endsWith(".jar")).sorted().toList()) index(path);
        }
        index(server.resolve("forge-1.7.10-10.13.4.1614-1.7.10-universal.jar"));
        index(server.resolve("minecraft_server.1.7.10.jar"));
        index(mod);
        int checked = 0;
        try (ZipFile zip = new ZipFile(mod.toFile())) {
            for (ZipEntry entry : Collections.list(zip.entries())) {
                if (!entry.getName().endsWith(".class")) continue;
                ClassNode node = new ClassNode();
                new ClassReader(zip.getInputStream(entry)).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                checked++;
                String caller = node.name;
                checkClass(caller, node.superName);
                for (String parent : node.interfaces) checkClass(caller, parent);
                for (FieldNode field : node.fields) descriptor(caller, field.desc);
                for (MethodNode method : node.methods) {
                    descriptor(caller, method.desc);
                    for (AbstractInsnNode insn : method.instructions) {
                        if (insn instanceof MethodInsnNode m) checkMember(caller, m.owner, m.name, m.desc, true, m.getOpcode() == Opcodes.INVOKESTATIC);
                        else if (insn instanceof FieldInsnNode f) checkMember(caller, f.owner, f.name, f.desc, false, f.getOpcode() == Opcodes.GETSTATIC || f.getOpcode() == Opcodes.PUTSTATIC);
                        else if (insn instanceof TypeInsnNode t) checkClass(caller, t.desc);
                        else if (insn instanceof LdcInsnNode l) constant(caller, l.cst);
                        else if (insn instanceof InvokeDynamicInsnNode d) {
                            descriptor(caller, d.desc);
                            constant(caller, d.bsm);
                            for (Object arg : d.bsmArgs) constant(caller, arg);
                        }
                    }
                }
            }
        }
        Files.createDirectories(output);
        Files.write(output.resolve("native-references.txt"), refs);
        Files.write(output.resolve("native-api-issues.txt"), issues);
        Files.write(output.resolve("forge-runtime-members.txt"), deferred);
        System.out.println("Mod classes checked: " + checked);
        System.out.println("Unique native references: " + refs.size());
        System.out.println("Unresolved native API references: " + issues.size());
        System.out.println("Minecraft SRG references deferred to real Forge startup: " + deferred.size());
        issues.forEach(System.out::println);
        for (ZipFile zip : archives) zip.close();
    }
}
