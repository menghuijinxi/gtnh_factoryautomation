package dev.gtnh.subnetinventoryprobe;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/** Disposable full-pack transformation test. Exits before Forge opens a world. */
@Mod(modid = "subnetinventoryprobe", version = "test", dependencies = "required-after:factoryautomation")
public final class SubnetInventoryProbe {
    private static final String TARGET = "appeng/container/implementations/ContainerMEMonitorable";
    private static final String CONSTRUCTOR =
            "(Lnet/minecraft/entity/player/InventoryPlayer;Lappeng/api/storage/ITerminalHost;Z)V";
    private final List<String> report = new ArrayList<>();
    private int checks;

    @Mod.EventHandler
    public void loaded(FMLLoadCompleteEvent event) throws Exception {
        int exitCode = 0;
        try {
            verify();
        } catch (Throwable error) {
            exitCode = 1;
            error.printStackTrace();
            report.add("FAIL " + error);
        }
        report.add("Checks=" + checks + "; native GTNH 2.9.2 transformations; no world opened.");
        Path output = Paths.get(System.getProperty("subnet.probe.output"));
        Files.createDirectories(output);
        Files.write(output.resolve(exitCode == 0 ? "complete.txt" : "failed.txt"), report, StandardCharsets.UTF_8);
        System.out.println("SUBNET_INVENTORY_PROBE_EXIT=" + exitCode);
        System.out.flush();
        System.err.flush();
        FMLCommonHandler.instance().exitJava(exitCode, false);
    }

    private void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
        report.add("PASS " + message);
        checks++;
    }

    private void verify() throws Exception {
        // Force the real LaunchClassLoader to transform the native AE2 class.
        Class<?> target = Class.forName(TARGET.replace('/', '.'));
        require(target.getName().equals(TARGET.replace('/', '.')), "native ContainerMEMonitorable loaded");
        Path exported = Paths.get(".mixin.out", "class", TARGET + ".class");
        require(Files.isRegularFile(exported), "Mixin exported the transformed native class");
        byte[] bytes = Files.readAllBytes(exported);
        Files.copy(exported, Paths.get(System.getProperty("subnet.probe.output"), "ContainerMEMonitorable.transformed.class"));
        final int[] constructor = new int[3];
        final int[] tick = new int[3];
        final int[] delegates = new int[2];
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM5) {
            @Override
            public MethodVisitor visitMethod(int access, final String name, String descriptor, String signature, String[] exceptions) {
                final int[] counts;
                final String redirect;
                if ("<init>".equals(name) && CONSTRUCTOR.equals(descriptor)) {
                    counts = constructor;
                    redirect = "factoryautomation$initialMonitor";
                } else if ("func_75142_b".equals(name) && "()V".equals(descriptor)) {
                    counts = tick;
                    redirect = "factoryautomation$currentMonitor";
                } else {
                    counts = null;
                    redirect = null;
                }
                if (counts != null) counts[0]++;
                final int delegate = name.contains("factoryautomation$initialMonitor") ? 0
                        : name.contains("factoryautomation$currentMonitor") ? 1 : -1;
                if (counts == null && delegate < 0) return null;
                return new MethodVisitor(Opcodes.ASM5) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String invoked, String descriptor, boolean isInterface) {
                        if (counts != null) {
                            if (TARGET.equals(owner) && invoked.contains(redirect)) counts[1]++;
                            if ("appeng/api/storage/ITerminalHost".equals(owner) && "getMEMonitor".equals(invoked)) counts[2]++;
                        }
                        if (delegate >= 0 && TARGET.equals(owner)
                                && invoked.contains("factoryautomation$inventoryMonitor")) delegates[delegate]++;
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        report.add("OBSERVE constructor methods=" + constructor[0] + ", initialMonitor calls=" + constructor[1]
                + ", direct host getMEMonitor calls=" + constructor[2]);
        report.add("OBSERVE func_75142_b methods=" + tick[0] + ", currentMonitor calls=" + tick[1]
                + ", direct host getMEMonitor calls=" + tick[2]);
        report.add("OBSERVE shared cache delegations: constructor=" + delegates[0] + ", tick=" + delegates[1]);
        require(constructor[0] == 1 && constructor[1] == 1 && constructor[2] == 0,
                "native three-argument constructor uses only initialMonitor redirect");
        require(tick[0] == 1 && tick[1] == 1 && tick[2] == 0,
                "native SRG func_75142_b uses only currentMonitor redirect");
        require(delegates[0] == 1 && delegates[1] == 1,
                "constructor and runtime tick both delegate to the shared inventoryMonitor cache");
    }
}
