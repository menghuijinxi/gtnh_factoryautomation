package dev.gtnh.factoryautomation.ae.diagnostic;

import static org.junit.Assert.*;

import java.io.InputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/** Check every injection against the pinned native bytecode, including both AE2FC fluid paths. */
public class TransferHookTest {

    @Test
    public void storageHooksMatchTheNativeDelegates() throws Exception {
        assertCalls(
            "appeng/me/storage/MEInventoryHandler",
            "injectItems",
            "appeng/api/storage/IMEInventoryHandler",
            "injectItems");
        assertCalls(
            "appeng/me/storage/MEInventoryHandler",
            "extractItems",
            "appeng/api/storage/IMEInventoryHandler",
            "extractItems");
    }

    @Test
    public void exportHookIncludesNormalAndCraftedItemsAndFluidBusInheritsIt() throws Exception {
        assertCalls(
            "appeng/parts/automation/PartBaseExportBus",
            "pushItemIntoTarget",
            "appeng/util/InventoryAdaptor",
            "addStack");
        assertCalls(
            "appeng/parts/automation/PartBaseExportBus",
            "injectCraftedItems",
            "appeng/util/InventoryAdaptor",
            "addStack");
        ClassReader fluid = reader("com/glodblock/github/common/parts/PartFluidExportBus");
        assertEquals("appeng/parts/automation/PartBaseExportBus", fluid.getSuperName());
    }

    @Test
    public void itemAndFluidImportHooksMatchTheirDifferentNativeInsertionPaths() throws Exception {
        assertCalls("appeng/parts/automation/PartImportBus", "importStuff", "appeng/util/Platform", "poweredInsert");
        assertCalls(
            "com/glodblock/github/common/parts/PartFluidImportBus",
            "importStuff",
            "appeng/api/storage/IMEMonitor",
            "injectItems");
    }

    private static void assertCalls(String type, String method, String owner, String target) throws Exception {
        Set<String> signatures = new HashSet<>();
        reader(type).accept(new ClassVisitor(Opcodes.ASM5) {

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                String[] exceptions) {
                if (!name.equals(method)) return null;
                return new MethodVisitor(Opcodes.ASM5) {

                    @Override
                    public void visitMethodInsn(int opcode, String calledOwner, String called, String desc,
                        boolean itf) {
                        if (calledOwner.equals(owner) && called.equals(target)) signatures.add(desc);
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        String args = owner.equals("appeng/util/Platform")
            ? "Lappeng/api/networking/energy/IEnergySource;Lappeng/api/storage/IMEInventory;Lappeng/api/storage/data/IAEStack;Lappeng/api/networking/security/BaseActionSource;"
            : owner.equals("appeng/util/InventoryAdaptor")
                ? "Lappeng/api/storage/data/IAEStack;Lappeng/api/config/InsertionMode;"
                : "Lappeng/api/storage/data/IAEStack;Lappeng/api/config/Actionable;Lappeng/api/networking/security/BaseActionSource;";
        assertEquals(new HashSet<>(Arrays.asList("(" + args + ")Lappeng/api/storage/data/IAEStack;")), signatures);
    }

    private static ClassReader reader(String type) throws Exception {
        try (InputStream stream = TransferHookTest.class.getResourceAsStream("/" + type + ".class")) {
            assertNotNull(type, stream);
            return new ClassReader(stream);
        }
    }
}
