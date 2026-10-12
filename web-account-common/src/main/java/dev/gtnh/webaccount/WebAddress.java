package dev.gtnh.webaccount;

import java.net.IDN;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.Locale;

/** Address parsing without DNS lookups or any global client/server address state. */
public final class WebAddress {

    private WebAddress() {}

    public static String httpsOrigin(String value) {
        URI uri = URI.create(value);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawAuthority() == null
            || uri.getRawUserInfo() != null
            || uri.getRawQuery() != null
            || uri.getRawFragment() != null
            || (!uri.getRawPath()
                .isEmpty() && !"/".equals(uri.getRawPath())))
            throw new IllegalArgumentException("invalid_origin");
        return requestOrigin(uri.getRawAuthority());
    }

    public static String requestOrigin(String host) {
        Address address = address(host, 443);
        return origin(address.host, address.port);
    }

    /** The saved name preserves TLS SNI; the live socket supplies the actual port, including SRV ports. */
    public static String gameOrigin(String enteredAddress, InetSocketAddress peer, String publicUrl) {
        if (publicUrl != null && !publicUrl.isEmpty()) return httpsOrigin(publicUrl);
        if (peer == null || peer.getPort() < 1) return "";
        if (enteredAddress != null && !enteredAddress.trim()
            .isEmpty()) {
            try {
                String entered = enteredAddress.trim();
                if (!entered.startsWith("[") && entered.indexOf(':') != entered.lastIndexOf(':'))
                    entered = "[" + entered + "]";
                Address address = address(entered, 25565);
                return origin(address.host, peer.getPort());
            } catch (IllegalArgumentException invalid) {
                // A direct LAN connection may have no usable saved name; use its current peer below.
            }
        }
        String host = peer.getAddress() == null ? peer.getHostString()
            : peer.getAddress()
                .getHostAddress();
        if (host.indexOf(':') >= 0) host = "[" + host + "]";
        try {
            Address address = address(host, peer.getPort());
            return origin(address.host, address.port);
        } catch (IllegalArgumentException unsupported) {
            return "";
        }
    }

    private static String origin(String host, int port) {
        return "https://" + host + (port == 443 ? "" : ":" + port);
    }

    private static Address address(String value, int defaultPort) {
        if (value == null || value.isEmpty()
            || value.length() > 512
            || !value.equals(value.trim())
            || value.chars()
                .anyMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c))
            || value.indexOf('/') >= 0
            || value.indexOf('\\') >= 0
            || value.indexOf('@') >= 0
            || value.indexOf('?') >= 0
            || value.indexOf('#') >= 0
            || value.indexOf(',') >= 0) throw new IllegalArgumentException("invalid_host");
        String host;
        String suffix;
        if (value.startsWith("[")) {
            int close = value.indexOf(']');
            if (close < 2) throw new IllegalArgumentException("invalid_host");
            host = value.substring(0, close + 1)
                .toLowerCase(Locale.ROOT);
            if (host.indexOf('%') >= 0 || URI.create("https://" + host)
                .getHost() == null) throw new IllegalArgumentException("invalid_host");
            suffix = value.substring(close + 1);
        } else {
            int colon = value.indexOf(':');
            host = colon < 0 ? value : value.substring(0, colon);
            suffix = colon < 0 ? "" : value.substring(colon);
            host = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES)
                .toLowerCase(Locale.ROOT);
            if (host.isEmpty() || host.length() > 253) throw new IllegalArgumentException("invalid_host");
        }
        int port = defaultPort;
        if (!suffix.isEmpty()) {
            if (!suffix.matches(":[0-9]{1,5}")) throw new IllegalArgumentException("invalid_host");
            port = Integer.parseInt(suffix.substring(1));
        }
        if (port < 1 || port > 65535) throw new IllegalArgumentException("invalid_host");
        return new Address(host, port);
    }

    private static final class Address {

        final String host;
        final int port;

        Address(String host, int port) {
            this.host = host;
            this.port = port;
        }
    }
}
