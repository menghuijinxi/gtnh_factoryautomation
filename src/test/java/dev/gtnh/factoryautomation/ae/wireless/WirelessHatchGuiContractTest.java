package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.io.InputStream;

import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/** Inspect the GUI wiring without initializing GregTech registries or an actual game client. */
public class WirelessHatchGuiContractTest {

    @Test
    public void everyVariantKeepsOriginalGtGuiAndAddsTheSharedSelector() throws Exception {
        for (String variant : new String[] { "WirelessInputBus", "WirelessInputHatch", "WirelessOutputBus",
            "WirelessOutputHatch", "WirelessCraftingInput" }) {
            boolean[] seen = new boolean[3];
            inspect(variant, new ClassVisitor(Opcodes.ASM5) {

                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                    if ("forceUseMui2".equals(name)) {
                        return new MethodVisitor(Opcodes.ASM5) {

                            @Override
                            public void visitInsn(int opcode) {
                                if (opcode == Opcodes.ICONST_1) seen[0] = true;
                            }
                        };
                    }
                    if (!"buildUI".equals(name)) return null;
                    return new MethodVisitor(Opcodes.ASM5) {

                        @Override
                        public void visitMethodInsn(int opcode, String owner, String called, String desc,
                            boolean isInterface) {
                            if (opcode == Opcodes.INVOKESPECIAL && called.equals("buildUI")
                                && owner.startsWith("gregtech/")) seen[1] = true;
                            if (owner.equals("dev/gtnh/factoryautomation/gui/WirelessHatchGui")
                                && called.equals("attach")) seen[2] = true;
                        }
                    };
                }
            });
            assertTrue(variant + " must expose the native GUI even when the global MUI2 switch is off", seen[0]);
            assertTrue(variant + " must retain the original GT inventory GUI", seen[1]);
            assertTrue(variant + " must expose the common network selector", seen[2]);
        }
    }

    @Test
    public void interactionDoesNotDependOnFactoryCommandItem() throws Exception {
        boolean[] requiresTool = { false };
        inspect("WirelessRuntime", new ClassVisitor(Opcodes.ASM5) {

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                String[] exceptions) {
                if (!"interact".equals(name)) return null;
                return new MethodVisitor(Opcodes.ASM5) {

                    @Override
                    public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
                        if (owner.equals("dev/gtnh/factoryautomation/FactoryAutomation") && name.equals("commandItem"))
                            requiresTool[0] = true;
                    }
                };
            }
        });
        assertFalse("Wireless configuration must not require the command item", requiresTool[0]);
    }

    private static void inspect(String name, ClassVisitor visitor) throws Exception {
        String path = "/dev/gtnh/factoryautomation/ae/wireless/" + name + ".class";
        try (InputStream stream = WirelessHatchGuiContractTest.class.getResourceAsStream(path)) {
            assertNotNull(path, stream);
            new ClassReader(stream).accept(visitor, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
    }
}
