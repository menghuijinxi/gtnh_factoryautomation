package dev.gtnh.webshell;

import java.net.IDN;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/** Validate user input without connecting to, or embedding, any server. */
public final class ServerAddress {
    private ServerAddress() {}

    public static String normalize(String input) {
        String value = input == null ? "" : input.trim();
        if (value.isEmpty()) throw new IllegalArgumentException("请输入网页端网址");
        if (value.length() > 4096) throw new IllegalArgumentException("网址过长");
        if (java.util.regex.Pattern.compile("[\\s\\p{Cntrl}]").matcher(value).find() || value.indexOf('\\') >= 0) {
            throw new IllegalArgumentException("网址不能包含空格、换行或反斜杠");
        }
        // A host with a port is not a URI scheme. Reject actual non-web schemes below.
        if (!value.contains("://")) {
            if (value.matches("(?i)^(javascript|data|file|content|intent|ftp|mailto):.*")) {
                throw new IllegalArgumentException("只支持 HTTP 或 HTTPS 网页地址");
            }
            value = "https://" + value;
        }
        try {
            URI uri = new URI(value);
            String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
            if (!scheme.equals("https") && !scheme.equals("http")) {
                throw new IllegalArgumentException("只支持 HTTP 或 HTTPS 网页地址");
            }
            String authority = uri.getRawAuthority();
            if (authority == null || authority.isEmpty() || authority.contains("@")) {
                throw new IllegalArgumentException("请输入完整地址，且不要在网址中填写账号密码");
            }
            String host;
            int port = -1;
            if (authority.startsWith("[")) {
                host = uri.getHost();
                if (host == null) throw new IllegalArgumentException("IPv6 地址格式不正确");
                port = uri.getPort();
                String tail = authority.substring(authority.indexOf(']') + 1);
                if (!tail.isEmpty() && !tail.matches(":[0-9]+")) {
                    throw new IllegalArgumentException("端口格式不正确");
                }
            } else {
                int colon = authority.lastIndexOf(':');
                String hostname = colon < 0 ? authority : authority.substring(0, colon);
                if (colon >= 0) {
                    String number = authority.substring(colon + 1);
                    if (!number.matches("[0-9]{1,5}")) throw new IllegalArgumentException("端口格式不正确");
                    port = Integer.parseInt(number);
                }
                host = IDN.toASCII(hostname, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
                if (host.isEmpty() || host.length() > 253) throw new IllegalArgumentException("服务器地址不正确");
            }
            if (port < -1 || port == 0 || port > 65535) throw new IllegalArgumentException("端口应为 1～65535");
            if ((scheme.equals("https") && port == 443) || (scheme.equals("http") && port == 80)) port = -1;
            String path = uri.getRawPath();
            return scheme + "://" + host.toLowerCase(Locale.ROOT) + (port == -1 ? "" : ":" + port)
                + (path == null || path.isEmpty() ? "/" : path)
                + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery())
                + (uri.getRawFragment() == null ? "" : "#" + uri.getRawFragment());
        } catch (URISyntaxException | NumberFormatException ex) {
            throw new IllegalArgumentException("网址格式不正确，请检查地址和端口");
        }
    }

    public static String host(String url) {
        return URI.create(url).getHost();
    }
}
