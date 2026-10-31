package dev.gtnh.frameagent;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.AdviceAdapter;
import org.objectweb.asm.commons.Method;

/** Measures final, post-mixin bytecode; no source mod files are patched. */
public final class FrameAgent {
    private static final String METRICS = "sun/gtnhprobe/Metrics";
    public static void premain(String arguments, Instrumentation inst) {
        inst.addTransformer(new ClassFileTransformer() {
            @Override public byte[] transform(ClassLoader loader, String name, Class<?> type, ProtectionDomain domain, byte[] data) {
                if (!candidate(name)) return null;
                try {
                    ClassReader reader = new ClassReader(data);
                    ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
                    final int[] count = {0};
                    reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
                        @Override public MethodVisitor visitMethod(int access, String method, String desc, String signature, String[] exceptions) {
                            MethodVisitor base = super.visitMethod(access, method, desc, signature, exceptions);
                            final int id = metric(name, method, desc);
                            if (id < 0 || (access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE | Opcodes.ACC_BRIDGE)) != 0) return base;
                            count[0]++;
                            return new AdviceAdapter(Opcodes.ASM9, base, access, method, desc) {
                                int start;
                                @Override protected void onMethodEnter() {
                                    if (id == 6 || id == 12 || id == 16) {
                                        push(id); invokeStatic(Type.getObjectType(METRICS), new Method("gate", "(I)Z"));
                                        Label go = new Label(); ifZCmp(EQ, go);
                                        Type result = Type.getReturnType(desc);
                                        if (result.getSort() == Type.INT) push(0);
                                        visitInsn(result.getOpcode(Opcodes.IRETURN)); mark(go);
                                        // Explicit frame for the new conditional; COMPUTE_FRAMES would resolve early game classes.
                                        java.util.ArrayList<Object> locals = new java.util.ArrayList<>();
                                        if ((access & Opcodes.ACC_STATIC) == 0) locals.add(name);
                                        for (Type arg : Type.getArgumentTypes(desc)) {
                                            switch (arg.getSort()) {
                                                case Type.FLOAT: locals.add(Opcodes.FLOAT); break;
                                                case Type.LONG: locals.add(Opcodes.LONG); break;
                                                case Type.DOUBLE: locals.add(Opcodes.DOUBLE); break;
                                                case Type.OBJECT: locals.add(arg.getInternalName()); break;
                                                case Type.ARRAY: locals.add(arg.getDescriptor()); break;
                                                default: locals.add(Opcodes.INTEGER);
                                            }
                                        }
                                        visitFrame(Opcodes.F_NEW, locals.size(), locals.toArray(), 0, new Object[0]);
                                    }
                                    push(id); invokeStatic(Type.getObjectType(METRICS), new Method("begin", "(I)J"));
                                    start = newLocal(Type.LONG_TYPE); storeLocal(start);
                                    if (id == 11) { loadArg(0); invokeStatic(Type.getObjectType(METRICS), new Method("event", "(I)V")); }
                                }
                                @Override protected void onMethodExit(int opcode) {
                                    if (start == 0) return;
                                    push(id); loadLocal(start); invokeStatic(Type.getObjectType(METRICS), new Method("end", "(IJ)V"));
                                    if (id == 7) { loadArg(0); loadLocal(start); invokeStatic(Type.getObjectType(METRICS), new Method("tile", "(Ljava/lang/Object;J)V")); }
                                }
                            };
                        }
                    }, ClassReader.EXPAND_FRAMES);
                    if (count[0] > 0) { System.out.println("[FrameAgent] " + name + " methods=" + count[0]); return writer.toByteArray(); }
                } catch (Throwable failure) { System.err.println("[FrameAgent] FAILED " + name); failure.printStackTrace(); }
                return null;
            }
        });
        System.out.println("[FrameAgent] instrumentation registered");
    }
    private static boolean candidate(String name) {
        return name != null && (name.startsWith("com/gtnewhorizons/angelica/rendering/")
            || name.startsWith("org/embeddedt/embeddium/impl/render/")
            || name.equals("gregtech/common/render/GTRendererBlock")
            || name.equals("gregtech/api/metatileentity/BaseMetaTileEntity")
            || name.equals("gregtech/api/metatileentity/CommonBaseMetaTileEntity")
            || name.equals("net/minecraft/client/Minecraft")
            || name.equals("net/minecraft/client/renderer/EntityRenderer")
            || name.equals("net/minecraft/client/renderer/texture/TextureMap")
            || name.equals("net/minecraft/client/network/NetHandlerPlayClient")
            || name.equals("net/minecraft/network/NetworkManager")
            || name.equals("net/minecraft/server/MinecraftServer")
            || name.equals("net/minecraft/client/renderer/RenderGlobal")
            || name.equals("net/minecraft/client/multiplayer/WorldClient")
            || name.equals("net/minecraft/client/shader/Framebuffer")
            || name.equals("net/minecraftforge/client/GuiIngameForge")
            || name.endsWith("/lighting/LightingEngine")
            || name.equals("org/lwjglx/opengl/Display")
            || name.equals("org/lwjglx/opengl/Sync")
            || name.equals("org/lwjgl/opengl/Display"));
    }
    private static int metric(String owner, String name, String desc) {
        if (owner.endsWith("/CeleritasWorldRenderer")) {
            if (name.equals("setupTerrain")) return 1;
            if (name.equals("drawChunkLayer")) return 5;
            if (name.equals("renderBlockEntities")) return 6;
            if (name.equals("dispatchTE")) return 7;
            if (name.equals("runFrameIdleWork")) return 21;
        }
        if (owner.endsWith("/AngelicaRenderSectionManager")) {
            if (name.equals("uploadChunks")) return 2;
            if (name.equals("updateChunks")) return 3;
        }
        if (owner.endsWith("/RenderSectionManager")) {
            if (name.equals("scheduleRebuild")) return 16;
            if (name.equals("createTerrainRenderList")) return 17;
        }
        if (owner.endsWith("/AngelicaRenderQueue") && name.equals("processTasks")) return 4;
        if (owner.endsWith("/AngelicaChunkBuilderMeshingTask")) {
            if (name.equals("execute")) return 8;
            if (name.equals("processDeferredBlocks")) return 9;
        }
        if (owner.contains("Sort") && owner.contains("Task") && name.equals("execute")) return 15;
        if (owner.endsWith("/GTRendererBlock") && name.equals("renderWorldBlock")) return 10;
        if (owner.endsWith("/BaseMetaTileEntity") && (name.equals("func_145842_c") || name.equals("receiveClientEvent"))) return 11;
        if (owner.endsWith("/CommonBaseMetaTileEntity") && name.equals("issueTextureUpdate")) return 12;
        if (owner.equals("net/minecraft/client/Minecraft") && (name.equals("func_71407_l") || name.equals("runTick"))) return 13;
        if (owner.equals("net/minecraft/client/Minecraft")) {
            if (name.equals("func_71411_J") || name.equals("runGameLoop")) return 24;
            if (name.equals("func_147120_f")) return 20;
        }
        if (owner.endsWith("/EntityRenderer") && (name.equals("func_78471_a") || name.equals("renderWorld"))) return 0;
        if (owner.endsWith("/EntityRenderer") && (name.equals("func_78480_b") || name.equals("updateCameraAndRender"))) return 25;
        if (owner.endsWith("/TextureMap") && (name.equals("func_94248_c") || name.equals("updateAnimations"))) return 14;
        if (owner.endsWith("/NetHandlerPlayClient")) {
            if (desc.contains("S21PacketChunkData")) return 18;
            if (desc.contains("S23PacketBlockChange") || desc.contains("S22PacketMultiBlockChange")) return 19;
        }
        if (owner.endsWith("/Display") && name.equals("swapBuffers")) return 26;
        if (owner.endsWith("/Sync") && name.equals("sync")) return 27;
        if (owner.endsWith("/NetworkManager") && (name.equals("func_74428_b") || name.equals("processReceivedPackets"))) return 28;
        if (owner.equals("net/minecraft/server/MinecraftServer") && (name.equals("func_71217_p") || name.equals("tick"))) return 30;
        if (owner.endsWith("/LightingEngine") && name.equals("processLightUpdates")) return 31;
        if (owner.endsWith("/WorldClient") && (name.equals("func_72835_b") || name.equals("tick"))) return 32;
        if (owner.endsWith("/RenderGlobal") && (name.equals("func_147589_a") || name.equals("renderEntities"))) return 22;
        if (owner.endsWith("/GuiIngameForge") && (name.equals("func_73830_a") || name.equals("renderGameOverlay"))) return 33;
        if (owner.endsWith("/Framebuffer") && (name.equals("func_147615_c") || name.equals("framebufferRender"))) return 35;
        return -1;
    }
}
