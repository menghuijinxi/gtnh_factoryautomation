package dev.gtnh.portprobe.core;

import net.minecraft.launchwrapper.IClassTransformer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

public final class NetworkSystemTransformer implements IClassTransformer {

    private static final Logger LOG = LogManager.getLogger("SinglePortHttpProbe");
    private static final String HOOK = "dev/gtnh/portprobe/ProbeHooks";
    private static final String WRAP_DESCRIPTOR = "(Lio/netty/channel/ChannelHandler;)Lio/netty/channel/ChannelHandler;";

    @Override
    public byte[] transform(String name, String transformedName, byte[] original) {
        if (original == null || !"net.minecraft.network.NetworkSystem".equals(transformedName)) return original;
        ClassNode node = new ClassNode();
        new ClassReader(original).accept(node, 0);
        MethodInsnNode target = null;
        MethodNode targetMethod = null;
        int matches = 0;
        for (Object value : node.methods) {
            MethodNode method = (MethodNode) value;
            // The descriptor is identical in development and production; local memory channels are excluded.
            if (!"(Ljava/net/InetAddress;I)V".equals(method.desc)) continue;
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (!(insn instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) insn;
                if (HOOK.equals(call.owner) && "wrap".equals(call.name)) return original;
                if ("io/netty/bootstrap/ServerBootstrap".equals(call.owner) && "childHandler".equals(call.name)
                    && "(Lio/netty/channel/ChannelHandler;)Lio/netty/bootstrap/ServerBootstrap;".equals(call.desc)) {
                    target = call;
                    targetMethod = method;
                    matches++;
                }
            }
        }
        if (matches != 1) {
            LOG.error(
                "HTTP probe hook was NOT installed: expected one TCP initializer, found {}. Minecraft is unchanged.",
                matches);
            return original;
        }
        targetMethod.instructions
            .insertBefore(target, new MethodInsnNode(Opcodes.INVOKESTATIC, HOOK, "wrap", WRAP_DESCRIPTOR, false));
        // The added call has the same input/output stack type, so existing frames and max stack remain valid.
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        LOG.info("HTTP probe hook installed in Minecraft TCP initializer; no additional listening port.");
        return writer.toByteArray();
    }
}
