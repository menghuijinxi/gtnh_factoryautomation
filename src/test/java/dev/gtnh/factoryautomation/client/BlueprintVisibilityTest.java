package dev.gtnh.factoryautomation.client;

import static org.junit.Assert.*;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.renderer.culling.ClippingHelper;

import org.junit.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/** Check native clipping math and render ordering without initializing Minecraft or an OpenGL context. */
public class BlueprintVisibilityTest {

    @Test
    public void snapshotUsesCameraSpaceBeforeWorldTranslation() throws Exception {
        List<String> calls = new ArrayList<>();
        String path = "/dev/gtnh/factoryautomation/client/BlueprintClient.class";
        try (InputStream stream = getClass().getResourceAsStream(path)) {
            assertNotNull(path, stream);
            new ClassReader(stream).accept(new ClassVisitor(Opcodes.ASM5) {

                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                    if (!"render".equals(name)) return null;
                    return new MethodVisitor(Opcodes.ASM5) {

                        @Override
                        public void visitMethodInsn(int opcode, String owner, String name, String descriptor,
                            boolean isInterface) {
                            if (owner.equals("net/minecraft/client/renderer/culling/Frustrum")) calls.add(name);
                            if (owner.equals("org/lwjgl/opengl/GL11") && name.startsWith("glTranslate"))
                                calls.add("translate");
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        int snapshot = calls.indexOf("<init>");
        int position = calls.indexOf("setPosition");
        int translate = calls.indexOf("translate");
        int check = calls.indexOf("isBoundingBoxInFrustum");
        assertTrue("Frustrum must snapshot the unshifted camera matrix", snapshot >= 0 && snapshot < translate);
        assertTrue(
            "Set the camera position before shifting the render matrix",
            position > snapshot && position < translate);
        assertTrue("Retain visibility checks for large blueprints", check > translate);
    }

    @Test
    public void onScreenBlocksStayVisibleAtNonzeroCoordinatesAcrossYawAndPitch() {
        double[][] cameras = { { 0, 64, 0 }, { 257, 90, -321 }, { -4000, 64, 12000 } };
        int incorrectRejections = 0;
        int views = 0;
        for (double[] camera : cameras)
            for (int yaw = 0; yaw < 360; yaw += 5) for (int pitch : new int[] { -55, -20, 0, 20, 55 }) {
                double[] forward = forward(yaw, pitch);
                double[] center = { camera[0] + forward[0] * 10, camera[1] + forward[1] * 10,
                    camera[2] + forward[2] * 10 };
                assertTrue(
                    "Block at the center of the view must remain visible",
                    visible(frustum(yaw, pitch, new double[3]), camera, center));
                // Reproduce the old order: the captured matrix already subtracts the camera,
                // then Frustrum's bounding-box check subtracts it again.
                if (!visible(frustum(yaw, pitch, camera), camera, center)) incorrectRejections++;
                views++;
            }
        assertTrue(
            "The old double translation reproduces disappearance in most views",
            incorrectRejections > views / 2);
    }

    @Test
    public void offScreenAndBehindCameraBlocksStillGetCulled() {
        double[] camera = { 257, 90, -321 };
        for (int yaw = 0; yaw < 360; yaw += 15) {
            double[] forward = forward(yaw, 0);
            ClippingHelper clipping = frustum(yaw, 0, new double[3]);
            assertFalse(
                visible(
                    clipping,
                    camera,
                    new double[] { camera[0] - forward[0] * 10, camera[1], camera[2] - forward[2] * 10 }));
            double angle = Math.toRadians(yaw);
            assertFalse(
                visible(
                    clipping,
                    camera,
                    new double[] { camera[0] + forward[0] * 10 + Math.cos(angle) * 30, camera[1],
                        camera[2] + forward[2] * 10 + Math.sin(angle) * 30 }));
        }
    }

    private static boolean visible(ClippingHelper clipping, double[] camera, double[] center) {
        // Native Frustrum.isBoxInFrustum subtracts setPosition() coordinates before delegating.
        double x = center[0] - camera[0], y = center[1] - camera[1], z = center[2] - camera[2];
        return clipping.isBoxInFrustum(x - 0.5, y - 0.5, z - 0.5, x + 0.5, y + 0.5, z + 0.5);
    }

    private static ClippingHelper frustum(int yaw, int pitch, double[] matrixTranslation) {
        double[] f = forward(yaw, pitch);
        double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
        double[] right = { Math.cos(a), 0, Math.sin(a) };
        double[] up = { -Math.sin(a) * Math.sin(b), Math.cos(b), Math.cos(a) * Math.sin(b) };
        // Six planes for a 90-degree view, near=0.05 and far=512, evaluated by Minecraft's real helper.
        ClippingHelper clipping = new ClippingHelper();
        for (int side = 0; side < 6; side++) {
            double[] normal = new double[3];
            double d = side == 4 ? -0.05 : side == 5 ? 512 : 0;
            for (int axis = 0; axis < 3; axis++) {
                normal[axis] = side < 2 ? f[axis] + (side == 0 ? right[axis] : -right[axis])
                    : side < 4 ? f[axis] + (side == 2 ? up[axis] : -up[axis]) : side == 4 ? f[axis] : -f[axis];
                d -= normal[axis] * matrixTranslation[axis];
                clipping.frustum[side][axis] = (float) normal[axis];
            }
            clipping.frustum[side][3] = (float) d;
        }
        return clipping;
    }

    private static double[] forward(int yaw, int pitch) {
        double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
        return new double[] { -Math.sin(a) * Math.cos(b), -Math.sin(b), Math.cos(a) * Math.cos(b) };
    }
}
