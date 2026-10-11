package dev.gtnh.portprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import dev.gtnh.portprobe.core.NetworkSystemTransformer;

public class NetworkSystemTransformerTest {

    static byte[] classBytes(String name) throws Exception {
        try (InputStream input = NetworkSystemTransformerTest.class.getClassLoader()
            .getResourceAsStream(name.replace('.', '/') + ".class")) {
            if (input == null) throw new IllegalStateException("Class missing: " + name);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int size = input.read(buffer); size != -1; size = input.read(buffer)) bytes.write(buffer, 0, size);
            return bytes.toByteArray();
        }
    }

    @Test
    public void actualForgeNetworkSystemOnlyWrapsTcpInitializerAndIsIdempotent() throws Exception {
        byte[] original = classBytes("net.minecraft.network.NetworkSystem");
        NetworkSystemTransformer transformer = new NetworkSystemTransformer();
        byte[] patched = transformer
            .transform("net.minecraft.network.NetworkSystem", "net.minecraft.network.NetworkSystem", original);
        assertTrue(patched != original);
        ClassNode node = new ClassNode();
        new ClassReader(patched).accept(node, 0);
        int wrapped = 0;
        for (Object value : node.methods) {
            MethodNode method = (MethodNode) value;
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (!(insn instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) insn;
                if (!"dev/gtnh/portprobe/ProbeHooks".equals(call.owner)) continue;
                assertEquals("(Ljava/net/InetAddress;I)V", method.desc);
                assertEquals("wrap", call.name);
                wrapped++;
            }
        }
        assertEquals(1, wrapped);
        assertTrue(patched == transformer.transform("x", "net.minecraft.network.NetworkSystem", patched));
        assertTrue(original == transformer.transform("x", "net.minecraft.network.NetworkManager", original));
    }
}
