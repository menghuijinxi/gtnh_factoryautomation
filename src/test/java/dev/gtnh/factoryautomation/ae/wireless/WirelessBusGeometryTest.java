package dev.gtnh.factoryautomation.ae.wireless;

import static org.junit.Assert.*;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.ISaveHandler;
import net.minecraftforge.common.util.ForgeDirection;

import org.junit.Test;

import com.glodblock.github.common.parts.PartFluidExportBus;
import com.glodblock.github.common.parts.PartFluidImportBus;
import com.glodblock.github.common.parts.PartFluidInterface;
import com.glodblock.github.common.parts.PartFluidStorageBus;

import appeng.api.parts.IPart;
import appeng.parts.AEBasePart;
import appeng.parts.CableBusStorage;
import appeng.parts.automation.PartExportBus;
import appeng.parts.automation.PartImportBus;
import appeng.parts.misc.PartInterface;
import appeng.parts.misc.PartStorageBus;

/** Real AE/AE2FC part boxes, exercised through the wireless block's selection and collision methods. */
public class WirelessBusGeometryTest {

    private static final WirelessAEType[] TYPES = { WirelessAEType.STORAGE_BUS, WirelessAEType.IMPORT_BUS,
        WirelessAEType.EXPORT_BUS, WirelessAEType.FLUID_STORAGE_BUS, WirelessAEType.FLUID_EXPORT_BUS,
        WirelessAEType.INTERFACE_PART, WirelessAEType.DUAL_INTERFACE_PART, WirelessAEType.FLUID_IMPORT_BUS };
    private static final Class<?>[] PARTS = { PartStorageBus.class, PartImportBus.class, PartExportBus.class,
        PartFluidStorageBus.class, PartFluidExportBus.class, PartInterface.class, PartFluidInterface.class,
        PartFluidImportBus.class };
    private static final int X = -15, Y = 64, Z = 28;
    private static final double EPSILON = 0.00001;

    @Test
    public void allThinDevicesUseNativeBoundsOnEverySide() throws Exception {
        for (int i = 0; i < TYPES.length; i++) {
            for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
                BusWorld world = world(i, side);
                BlockWirelessDevice block = world.block;
                assertFalse(block.isOpaqueCube());
                assertFalse(block.renderAsNormalBlock());
                assertFalse(block.isNormalCube(world, X, Y, Z));
                assertFalse(block.isSideSolid(world, X, Y, Z, side));
                AxisAlignedBB box = block.getCollisionBoundingBoxFromPool(world, X, Y, Z);
                double[] widths = { box.maxX - box.minX, box.maxY - box.minY, box.maxZ - box.minZ };
                int axis = side.offsetX != 0 ? 0 : side.offsetY != 0 ? 1 : 2;
                assertEquals(i == 0 || i == 3 || i == 5 || i == 6 ? 4 / 16.0 : 5 / 16.0, widths[axis], EPSILON);
                for (double width : widths) assertTrue("No bus may occupy a full cube", width < 1);
                block.setBlockBoundsBasedOnState(world, X, Y, Z);
                assertEquals(box.minX - X, block.getBlockBoundsMinX(), EPSILON);
                assertEquals(box.maxY - Y, block.getBlockBoundsMaxY(), EPSILON);
                assertEquals(box.minZ - Z, block.getBlockBoundsMinZ(), EPSILON);
                AxisAlignedBB selected = block.getSelectedBoundingBoxFromPool(world, X, Y, Z);
                assertEquals(box.toString(), selected.toString());
            }
        }
    }

    @Test
    public void clickingTheVisibleCenterHitsTheNativeFaceOnEverySide() throws Exception {
        for (int i = 0; i < TYPES.length; i++) {
            for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
                BusWorld world = world(i, side);
                Vec3 center = Vec3.createVectorHelper(X + 0.5, Y + 0.5, Z + 0.5);
                Vec3 outside = center.addVector(side.offsetX * 2, side.offsetY * 2, side.offsetZ * 2);
                MovingObjectPosition hit = world.block.collisionRayTrace(world, X, Y, Z, outside, center);
                assertNotNull(TYPES[i] + " " + side, hit);
                assertEquals(side.ordinal(), hit.sideHit);
                assertEquals(X, hit.blockX);
                assertEquals(Y, hit.blockY);
                assertEquals(Z, hit.blockZ);
                assertEquals(X + 0.5 + side.offsetX * 0.5, hit.hitVec.xCoord, EPSILON);
                assertEquals(Y + 0.5 + side.offsetY * 0.5, hit.hitVec.yCoord, EPSILON);
                assertEquals(Z + 0.5 + side.offsetZ * 0.5, hit.hitVec.zCoord, EPSILON);
            }
        }
    }

    @Test
    public void emptyCornersNeitherBlockMovementNorInterceptClicks() throws Exception {
        for (int i = 0; i < TYPES.length; i++) {
            for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
                BusWorld world = world(i, side);
                Vec3 corner = Vec3.createVectorHelper(X + 0.03, Y + 0.03, Z + 0.03);
                Vec3 from = corner.addVector(side.offsetX * 2, side.offsetY * 2, side.offsetZ * 2);
                Vec3 to = corner.addVector(-side.offsetX * 2, -side.offsetY * 2, -side.offsetZ * 2);
                assertNull(world.block.collisionRayTrace(world, X, Y, Z, from, to));
                List<AxisAlignedBB> boxes = new ArrayList<>();
                AxisAlignedBB cornerMask = AxisAlignedBB.getBoundingBox(X, Y, Z, X + 0.05, Y + 0.05, Z + 0.05);
                world.block.addCollisionBoxesToList(world, X, Y, Z, cornerMask, boxes, null);
                assertTrue(boxes.isEmpty());
            }
        }
    }

    @Test
    public void movementCollisionsRetainSeparateNativeBoxesAndWorldOffsets() throws Exception {
        for (int i = 0; i < TYPES.length; i++) {
            BusWorld world = world(i, ForgeDirection.SOUTH);
            List<AxisAlignedBB> boxes = new ArrayList<>();
            world.block.addCollisionBoxesToList(
                world,
                X,
                Y,
                Z,
                AxisAlignedBB.getBoundingBox(X, Y, Z, X + 1, Y + 1, Z + 1),
                boxes,
                null);
            assertEquals(i == 5 || i == 6 ? 2 : i == 2 || i == 4 ? 4 : 3, boxes.size());
            for (AxisAlignedBB box : boxes) {
                assertTrue(box.minX >= X && box.maxX <= X + 1);
                assertTrue(box.minY >= Y && box.maxY <= Y + 1);
                assertTrue(box.minZ >= Z + 11 / 16.0 && box.maxZ <= Z + 1);
            }
        }
    }

    @Test
    public void ioPortRemainsAFullNativeDevice() {
        BlockWirelessDevice block = new BlockWirelessDevice(WirelessAEType.IO_PORT);
        assertTrue(block.isOpaqueCube());
        assertTrue(block.renderAsNormalBlock());
        assertEquals(appeng.tile.storage.TileIOPort.class, WirelessNativeTiles.IOPort.class.getSuperclass());
        assertTrue(WirelessDevice.class.isAssignableFrom(WirelessNativeTiles.IOPort.class));
    }

    @Test
    public void unloadedPartDoesNotCreateAnInvisibleFullCube() throws Exception {
        BusWorld world = new BusWorld(new BlockWirelessDevice(WirelessAEType.STORAGE_BUS));
        assertNull(
            world.block.collisionRayTrace(
                world,
                X,
                Y,
                Z,
                Vec3.createVectorHelper(X, Y, Z),
                Vec3.createVectorHelper(X + 1, Y + 1, Z + 1)));
        world.block.setBlockBoundsBasedOnState(world, X, Y, Z);
        assertEquals(world.block.getBlockBoundsMinX(), world.block.getBlockBoundsMaxX(), EPSILON);
        List<AxisAlignedBB> boxes = new ArrayList<>();
        world.block.addCollisionBoxesToList(
            world,
            X,
            Y,
            Z,
            AxisAlignedBB.getBoundingBox(X, Y, Z, X + 1, Y + 1, Z + 1),
            boxes,
            null);
        assertTrue(boxes.isEmpty());
    }

    private static BusWorld world(int index, ForgeDirection side) throws Exception {
        // Avoid initializing AE registries: geometry methods need only the native part and its orientation.
        Class<?> allocator = Class.forName("sun.misc.Unsafe");
        Field unsafe = allocator.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        AEBasePart part = (AEBasePart) allocator.getMethod("allocateInstance", Class.class)
            .invoke(unsafe.get(null), PARTS[index]);
        Field partSide = AEBasePart.class.getDeclaredField("side");
        partSide.setAccessible(true);
        partSide.set(part, side);
        BusWorld world = new BusWorld(new BlockWirelessDevice(TYPES[index]));
        world.tile = new TileWirelessBus();
        IPart[] parts = new IPart[6];
        parts[side.ordinal()] = part;
        Field sides = CableBusStorage.class.getDeclaredField("sides");
        sides.setAccessible(true);
        sides.set(world.tile.getCableBus(), parts);
        return world;
    }

    private static final class BusWorld extends World {

        private final BlockWirelessDevice block;
        private TileWirelessBus tile;

        private BusWorld(BlockWirelessDevice block) {
            super(
                (ISaveHandler) null,
                "test",
                new WorldProviderSurface(),
                new WorldSettings(0, WorldSettings.GameType.SURVIVAL, false, false, WorldType.DEFAULT),
                new Profiler());
            this.block = block;
        }

        @Override
        public TileEntity getTileEntity(int x, int y, int z) {
            return tile;
        }

        @Override
        public Block getBlock(int x, int y, int z) {
            return block;
        }

        @Override
        public int getBlockMetadata(int x, int y, int z) {
            return 0;
        }

        @Override
        protected IChunkProvider createChunkProvider() {
            return null;
        }

        @Override
        protected int func_152379_p() {
            return 0;
        }

        @Override
        public Entity getEntityByID(int id) {
            return null;
        }
    }
}
