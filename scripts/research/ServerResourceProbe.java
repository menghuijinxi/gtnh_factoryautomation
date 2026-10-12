import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import javax.imageio.ImageIO;

/**
 * Read-only feasibility probe. Runs without Minecraft, Forge, LWJGL, a display or a client instance.
 * This checks resource access and raster composition, not automatic ItemStack-to-texture resolution.
 * Example: java -Djava.awt.headless=true scripts/research/ServerResourceProbe.java MODS_DIR OUTPUT_DIR
 */
public class ServerResourceProbe {

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Expected MODS_DIR OUTPUT_DIR");
        Path mods = Paths.get(args[0]);
        Path output = Paths.get(args[1]);
        Files.createDirectories(output);
        List<File> jars = new ArrayList<>();
        File[] files = mods.toFile().listFiles();
        if (files == null) throw new IllegalArgumentException("Mods directory is not readable");
        for (File file : files) if (file.isFile() && file.getName().endsWith(".jar")) jars.add(file);
        Collections.sort(jars);

        StringBuilder report = new StringBuilder("jar,png_textures,item_textures,block_textures\n");
        long total = 0;
        int withTextures = 0;
        for (File file : jars) {
            int png = 0, items = 0, blocks = 0;
            try (ZipFile archive = new ZipFile(file)) {
                Enumeration<? extends ZipEntry> entries = archive.entries();
                while (entries.hasMoreElements()) {
                    String name = entries.nextElement().getName();
                    if (name.startsWith("assets/") && name.contains("/textures/") && name.endsWith(".png")) {
                        png++;
                        if (name.contains("/textures/items/")) items++;
                        if (name.contains("/textures/blocks/")) blocks++;
                    }
                }
            }
            total += png;
            if (png > 0) withTextures++;
            report.append(file.getName()).append(',').append(png).append(',').append(items).append(',').append(blocks).append('\n');
        }
        Files.write(output.resolve("resource-inventory.csv"), report.toString().getBytes(StandardCharsets.UTF_8));

        File gt = find(jars, "gregtech-");
        File ae = find(jars, "appliedenergistics2-");
        BufferedImage material = read(gt, "assets/gregtech/textures/items/materialicons/METALLIC/ingot.png");
        BufferedImage dust = read(gt, "assets/gregtech/textures/items/materialicons/METALLIC/dustImpure.png");
        BufferedImage overlay = read(gt, "assets/gregtech/textures/items/materialicons/METALLIC/dustImpure_OVERLAY.png");
        BufferedImage quartz = read(ae, "assets/appliedenergistics2/textures/items/ItemMaterial.CertusQuartzCrystal.png");
        BufferedImage processor = read(ae, "assets/appliedenergistics2/textures/items/ItemMaterial.LogicProcessor.png");
        BufferedImage machineFace = read(ae, "assets/appliedenergistics2/textures/blocks/BlockInterface.png");
        BufferedImage layered = tint(dust, 190, 100, 80);
        Graphics2D layerGraphics = layered.createGraphics();
        layerGraphics.drawImage(overlay, 0, 0, null);
        layerGraphics.dispose();

        BufferedImage sheet = new BufferedImage(1080, 290, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = sheet.createGraphics();
        graphics.setColor(new Color(241, 245, 248));
        graphics.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        graphics.setColor(new Color(26, 45, 57));
        graphics.setFont(new Font("SansSerif", Font.BOLD, 21));
        graphics.drawString("Server JAR resources / Java ImageIO / headless", 28, 38);
        graphics.setFont(new Font("SansSerif", Font.PLAIN, 14));
        graphics.drawString("Real mod textures; sample tints and cube projection demonstrate composition, not full game rendering.", 28, 64);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        drawCard(graphics, quartz, 0, "AE quartz", "Direct PNG");
        drawCard(graphics, processor, 1, "AE processor", "Direct PNG");
        drawCard(graphics, material, 2, "GT ingot base", "Material template");
        drawCard(graphics, tint(material, 220, 130, 70), 3, "GT sample tint", "RGB modulation");
        drawCard(graphics, layered, 4, "GT dust layers", "Tint + overlay");
        drawCard(graphics, null, 5, "AE cube sample", "Software projection");
        drawCube(graphics, machineFace, 962, 100, 76);
        graphics.dispose();
        ImageIO.write(sheet, "png", output.resolve("server-resource-probe.png").toFile());
        System.out.println("Headless=" + GraphicsEnvironment.isHeadless() + "; JARs=" + jars.size()
            + "; JARs with PNG textures=" + withTextures + "; PNG textures=" + total);
        System.out.println("Wrote " + output.resolve("server-resource-probe.png").toAbsolutePath());
    }

    private static File find(List<File> jars, String prefix) {
        for (File jar : jars) if (jar.getName().startsWith(prefix)) return jar;
        throw new IllegalArgumentException("Missing mod: " + prefix);
    }

    private static BufferedImage read(File file, String name) throws Exception {
        try (ZipFile archive = new ZipFile(file)) {
            ZipEntry entry = archive.getEntry(name);
            if (entry == null) throw new IllegalArgumentException("Missing resource: " + name);
            try (InputStream stream = archive.getInputStream(entry)) {
                BufferedImage image = ImageIO.read(stream);
                if (image == null) throw new IllegalArgumentException("Invalid PNG: " + name);
                // Fixture resources are square, not animation strips.
                if (image.getWidth() != image.getHeight()) throw new IllegalArgumentException("Expected square fixture: " + name);
                return image;
            }
        }
    }

    private static BufferedImage tint(BufferedImage source, int red, int green, int blue) {
        BufferedImage result = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < source.getHeight(); y++) for (int x = 0; x < source.getWidth(); x++) {
            int pixel = source.getRGB(x, y);
            result.setRGB(x, y, (pixel & 0xff000000) | (((pixel >> 16) & 255) * red / 255 << 16)
                | (((pixel >> 8) & 255) * green / 255 << 8) | ((pixel & 255) * blue / 255));
        }
        return result;
    }

    private static void drawCard(Graphics2D graphics, BufferedImage image, int column, String name, String detail) {
        int left = 18 + column * 174;
        graphics.setColor(Color.WHITE);
        graphics.fillRoundRect(left, 84, 160, 181, 12, 12);
        if (image != null) graphics.drawImage(image, left + 40, 104, 80, 80, null);
        graphics.setColor(new Color(26, 45, 57));
        graphics.setFont(new Font("SansSerif", Font.BOLD, 14));
        graphics.drawString(name, left + 12, 225);
        graphics.setFont(new Font("SansSerif", Font.PLAIN, 12));
        graphics.setColor(new Color(83, 102, 115));
        graphics.drawString(detail, left + 12, 245);
    }

    private static void drawCube(Graphics2D graphics, BufferedImage texture, int center, int top, int size) {
        // The three projected edges must have equal length. The old vertical edge used
        // the full width, while each top edge was only sqrt(5)/4 of that width.
        double halfWidth = size / 2.0;
        double edgeLength = size / Math.sqrt(3.0);
        double halfDrop = edgeLength / 2.0;
        double pixels = texture.getWidth();
        double dx = halfWidth / pixels;
        double dy = halfDrop / pixels;
        double dz = edgeLength / pixels;
        graphics.drawImage(texture, new AffineTransform(dx, dy, -dx, dy, center, top), null);
        graphics.drawImage(tint(texture, 190, 190, 190), new AffineTransform(dx, dy, 0, dz,
            center - halfWidth, top + halfDrop), null);
        graphics.drawImage(tint(texture, 150, 150, 150), new AffineTransform(dx, -dy, 0, dz,
            center, top + edgeLength), null);
    }
}
