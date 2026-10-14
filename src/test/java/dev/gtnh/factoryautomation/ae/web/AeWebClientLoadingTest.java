package dev.gtnh.factoryautomation.ae.web;

import static org.junit.Assert.*;

import org.junit.Test;

public class AeWebClientLoadingTest {

    @Test
    public void clientBlockAndScreensResolveWithoutAnyServerPlatformClasses() throws Exception {
        ClassLoader parent = getClass().getClassLoader();
        ClassLoader isolated = new ClassLoader(parent) {

            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("dev.gtnh.portprobe."))
                    throw new ClassNotFoundException("server-only platform is absent");
                if (!name.startsWith("dev.gtnh.factoryautomation.ae.web.")
                    && !name.startsWith("dev.gtnh.factoryautomation.machineweb."))
                    return super.loadClass(name, resolve);
                synchronized (getClassLoadingLock(name)) {
                    Class<?> type = findLoadedClass(name);
                    if (type == null) try (
                        java.io.InputStream input = parent.getResourceAsStream(name.replace('.', '/') + ".class")) {
                            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                            byte[] buffer = new byte[4096];
                            for (int n; (n = input.read(buffer)) != -1;) bytes.write(buffer, 0, n);
                            byte[] data = bytes.toByteArray();
                            type = defineClass(name, data, 0, data.length);
                        } catch (Exception e) {
                            throw new ClassNotFoundException(name, e);
                        }
                    if (resolve) resolveClass(type);
                    return type;
                }
            }
        };
        for (String name : new String[] { "WebContent", "BlockWebInterface", "TileWebInterface",
            "ContainerWebInterface", "GuiWebInterface" }) {
            Class<?> type = Class.forName("dev.gtnh.factoryautomation.ae.web." + name, false, isolated);
            assertTrue(type.getDeclaredMethods().length > 0);
            type.getDeclaredFields();
        }
        for (String name : new String[] { "MachineWebCover", "MachineWebItem" }) {
            Class<?> type = Class.forName("dev.gtnh.factoryautomation.machineweb." + name, false, isolated);
            assertTrue(type.getDeclaredMethods().length > 0);
            type.getDeclaredFields();
        }
    }
}
