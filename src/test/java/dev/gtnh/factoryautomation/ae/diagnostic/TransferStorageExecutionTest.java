package dev.gtnh.factoryautomation.ae.diagnostic;

import static org.junit.Assert.*;

import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.HashMap;
import java.util.Map;

import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.RemappingClassAdapter;
import org.objectweb.asm.commons.SimpleRemapper;

import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.storage.IMEInventory;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEStackType;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEFluidStackType;
import dev.gtnh.factoryautomation.ae.web.AeWebPlanTest;

/** Execute the pinned native handler with the real redirect bodies; do not call observation helpers in the test. */
public class TransferStorageExecutionTest {

    @BeforeClass
    public static void initialize() throws Exception {
        AeWebPlanTest.initializeVanilla();
    }

    @AfterClass
    public static void restore() throws Exception {
        AeWebPlanTest.restoreVanilla();
    }

    @After
    public void clear() {
        TransferObservations.clear();
    }

    @Test
    @SuppressWarnings("unchecked")
    public void realFluidOperationsAccumulateAcceptedAmountsAcrossRefreshesAndIgnoreSimulation() throws Exception {
        Class<?> type = wovenHandler();
        int[] writes = { 0 }, reads = { 0 };
        IMEInventoryHandler<IAEFluidStack> inventory = (IMEInventoryHandler<IAEFluidStack>) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[] { IMEInventoryHandler.class },
            (proxy, method, args) -> {
                switch (method.getName()) {
                    case "getAccess":
                        return AccessRestriction.READ_WRITE;
                    case "canAccept":
                        return true;
                    case "getStackType":
                        return AEFluidStackType.FLUID_STACK_TYPE;
                    case "injectItems":
                        writes[0]++;
                        return ((IAEFluidStack) args[0]).copy()
                            .setStackSize(250);
                    case "extractItems":
                        reads[0]++;
                        return ((IAEFluidStack) args[0]).copy()
                            .setStackSize(125);
                    default:
                        throw new AssertionError(method.getName());
                }
            });
        IMEInventoryHandler<IAEFluidStack> handler = (IMEInventoryHandler<IAEFluidStack>) type
            .getConstructor(IMEInventory.class, IAEStackType.class)
            .newInstance(inventory, AEFluidStackType.FLUID_STACK_TYPE);
        Fluid fluid = new Fluid("transfer_execution_" + java.util.UUID.randomUUID()).setGaseous(true);
        FluidRegistry.registerFluid(fluid);
        IAEFluidStack gas = AEFluidStack.create(new FluidStack(fluid, 1000));
        TransferObservations.Counter out = TransferObservations.watch(handler, gas, "main->subnet", false);
        TransferObservations.Counter in = TransferObservations.watch(handler, gas, "subnet->main", true);
        for (int refresh = 0; refresh < 3; refresh++) {
            assertSame(out, TransferObservations.watch(handler, gas.copy(), "main->subnet", false));
            handler.injectItems(gas.copy(), Actionable.SIMULATE, null);
            handler.injectItems(gas.copy(), Actionable.MODULATE, null);
            handler.extractItems(gas.copy(), Actionable.SIMULATE, null);
            handler.extractItems(gas.copy(), Actionable.MODULATE, null);
            assertEquals(BigInteger.valueOf(750L * (refresh + 1)), out.amount);
            assertEquals(BigInteger.valueOf(125L * (refresh + 1)), in.amount);
        }
        assertEquals(6, writes[0]);
        assertEquals(6, reads[0]);
    }

    private static Class<?> wovenHandler() throws Exception {
        String original = "appeng/me/storage/MEInventoryHandler";
        String mixin = "dev/gtnh/factoryautomation/mixin/MixinTransferStorage";
        String target = "dev/gtnh/factoryautomation/ae/diagnostic/NativeStorageExecution";
        Map<String, String> names = new HashMap<>();
        names.put(original, target);
        names.put(mixin, target);
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        ClassVisitor remapped = new RemappingClassAdapter(writer, new SimpleRemapper(names));
        read(original).accept(new ClassVisitor(Opcodes.ASM5, remapped) {

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (!name.equals("injectItems") && !name.equals("extractItems")) return method;
                return new MethodVisitor(Opcodes.ASM5, method) {

                    @Override
                    public void visitMethodInsn(int opcode, String owner, String called, String desc, boolean itf) {
                        if (owner.equals("appeng/api/storage/IMEInventoryHandler") && called.equals(name)) {
                            for (int local = 7; local >= 4; local--) super.visitVarInsn(Opcodes.ASTORE, local);
                            super.visitVarInsn(Opcodes.ALOAD, 0);
                            for (int local = 4; local <= 7; local++) super.visitVarInsn(Opcodes.ALOAD, local);
                            super.visitMethodInsn(
                                Opcodes.INVOKESPECIAL,
                                original,
                                name.equals("injectItems") ? "factoryautomation$insert" : "factoryautomation$extract",
                                "(Lappeng/api/storage/IMEInventoryHandler;" + desc.substring(1),
                                false);
                        } else super.visitMethodInsn(opcode, owner, called, desc, itf);
                    }
                };
            }

            @Override
            public void visitEnd() {}
        }, ClassReader.EXPAND_FRAMES);
        read(mixin).accept(new ClassVisitor(Opcodes.ASM5) {

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                String[] exceptions) {
                return name.contains("factoryautomation$")
                    ? remapped.visitMethod(access, name, descriptor, signature, exceptions)
                    : null;
            }
        }, ClassReader.EXPAND_FRAMES);
        remapped.visitEnd();
        byte[] bytes = writer.toByteArray();
        return new ClassLoader(TransferStorageExecutionTest.class.getClassLoader()) {

            Class<?> define() {
                return defineClass(target.replace('/', '.'), bytes, 0, bytes.length);
            }
        }.define();
    }

    private static ClassReader read(String name) throws Exception {
        try (InputStream input = TransferStorageExecutionTest.class.getResourceAsStream("/" + name + ".class")) {
            assertNotNull(name, input);
            return new ClassReader(input);
        }
    }
}
