package dev.gtnh.portprobe.cert;

import java.io.IOException;
import java.util.Hashtable;
import java.util.Locale;

import javax.naming.NamingEnumeration;
import javax.naming.directory.Attribute;
import javax.naming.directory.InitialDirContext;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import dev.gtnh.portprobe.ProbeSettings;

final class DnsPropagation {

    interface Resolver {

        boolean ready(String zone, String name, String value) throws Exception;
    }

    interface Lookup {

        Attribute get(String provider, String name, String type) throws Exception;
    }

    static final String DOH = "https://dns.alidns.com/resolve";
    static final Resolver AUTHORITATIVE = authoritative(DnsPropagation::lookup);

    static Resolver authoritative(Lookup lookup) {
        return (zone, name, value) -> {
            try {
                Attribute servers = lookup.get("dns:", zone, "NS");
                if (servers == null || servers.size() == 0) return false;
                NamingEnumeration<?> names = servers.getAll();
                try {
                    while (names.hasMore()) {
                        String server = names.next()
                            .toString();
                        if (!server.matches("[A-Za-z0-9.-]+")) return false;
                        Attribute records = lookup.get("dns://" + server + "/", name, "TXT");
                        boolean matched = false;
                        if (records != null) for (int i = 0; i < records.size(); i++) matched |= value.equals(
                            records.get(i)
                                .toString()
                                .replace("\"", "")
                                .replace(" ", ""));
                        if (!matched) return false;
                    }
                } finally {
                    names.close();
                }
                return true;
            } catch (javax.naming.NoInitialContextException error) {
                throw new IOException("dns_provider_unavailable", error);
            } catch (javax.naming.NamingException error) {
                throw new IOException(
                    "dns_lookup_" + error.getClass()
                        .getSimpleName(),
                    error);
            }
        };
    }

    static Resolver withHttpsFallback(Resolver direct, CertificateHttp.Transport http) {
        return new Resolver() {

            private long nextDirect;
            private long nextLog;

            @Override
            public boolean ready(String zone, String name, String value) throws Exception {
                if (Thread.currentThread()
                    .isInterrupted()) throw new InterruptedException();
                long now = System.currentTimeMillis();
                String reason = "txt_not_visible";
                if (now >= nextDirect) {
                    try {
                        if (direct.ready(zone, name, value)) return true;
                    } catch (InterruptedException interrupted) {
                        throw interrupted;
                    } catch (IOException unavailable) {
                        reason = unavailable.getClass()
                            .getSimpleName();
                        String code = unavailable.getMessage();
                        if (code != null && code.matches("dns_[A-Za-z0-9_]{1,100}")) reason = code;
                    }
                    nextDirect = now + 60000;
                }
                boolean log = now >= nextLog;
                if (log) {
                    ProbeSettings.LOG.info(
                        "Direct DNS propagation check not ready for {} ({}); checking public DNS over HTTPS.",
                        zone,
                        reason);
                    nextLog = now + 60000;
                }
                try {
                    CertificateHttp.Response response = http.request(
                        "GET",
                        DOH + "?name=" + AliDns.encode(name) + "&type=16",
                        "application/dns-json",
                        null);
                    if (response.status >= 200 && response.status < 300 && matches(response.json(), name, value)) {
                        ProbeSettings.LOG.info(
                            "ACME TXT visible through public DNS over HTTPS for {}; final validation is performed by the CA.",
                            zone);
                        return true;
                    }
                } catch (InterruptedException interrupted) {
                    throw interrupted;
                } catch (IOException unavailable) {
                    if (log) ProbeSettings.LOG.warn(
                        "Public DNS over HTTPS check unavailable for {} ({}); DNS verification will retry.",
                        zone,
                        unavailable.getClass()
                            .getSimpleName());
                }
                return false;
            }
        };
    }

    static boolean matches(JsonObject object, String name, String value) {
        try {
            if (!"0".equals(CertificateHttp.text(object, "Status")) || (object.has("TC") && object.get("TC")
                .getAsBoolean())
                || !object.has("Answer")
                || !object.get("Answer")
                    .isJsonArray())
                return false;
            for (JsonElement element : object.getAsJsonArray("Answer")) {
                if (!element.isJsonObject()) continue;
                JsonObject answer = element.getAsJsonObject();
                String owner = CertificateHttp.text(answer, "name")
                    .replaceAll("\\.$", "")
                    .toLowerCase(Locale.ROOT);
                if (!name.equalsIgnoreCase(owner) || !"16".equals(CertificateHttp.text(answer, "type"))) continue;
                String data = CertificateHttp.text(answer, "data");
                if (value.equals(data)) return true;
                if (data.matches("\"[A-Za-z0-9_-]*\"(?:\\s*\"[A-Za-z0-9_-]*\")*") && value.equals(
                    data.replace("\"", "")
                        .replaceAll("\\s", "")))
                    return true;
            }
        } catch (RuntimeException malformed) {
            return false;
        }
        return false;
    }

    static Attribute lookup(String provider, String name, String type) throws Exception {
        Hashtable<String, String> environment = new Hashtable<>();
        environment.put("java.naming.factory.initial", "com.sun.jndi.dns.DnsContextFactory");
        environment.put("java.naming.provider.url", provider);
        environment.put("com.sun.jndi.dns.timeout.initial", "2000");
        environment.put("com.sun.jndi.dns.timeout.retries", "1");
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        // Forge's LaunchClassLoader cannot find JDK module providers such as com.sun.jndi.dns.
        // Restrict this override to the lookup; always restore the game's loader afterwards.
        thread.setContextClassLoader(ClassLoader.getSystemClassLoader());
        try {
            InitialDirContext context = new InitialDirContext(environment);
            try {
                return context.getAttributes(name, new String[] { type })
                    .get(type);
            } finally {
                context.close();
            }
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    private DnsPropagation() {}
}
