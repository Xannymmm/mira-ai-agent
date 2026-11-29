package com.sal.miraaiagent.tools;

import okhttp3.Dns;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.List;
import java.util.regex.Pattern;

/** Validates outbound tool URLs and connects only to the addresses approved for the request. */
final class PublicUrlClient {
    static final PublicUrlClient DEFAULT = new PublicUrlClient(Dns.SYSTEM, new OkHttpClient.Builder());
    private static final int MAX_REDIRECTS = 3;
    private static final Pattern IPV4_NUMBER = Pattern.compile("(?i)[0-9]+|0x[0-9a-f]*");

    private final Dns resolver;
    private final OkHttpClient client;

    PublicUrlClient(Dns resolver, OkHttpClient.Builder clientBuilder) {
        this.resolver = resolver;
        this.client = clientBuilder.proxy(Proxy.NO_PROXY)
                .followRedirects(false)
                .followSslRedirects(false)
                .build();
    }

    Response get(String url) throws IOException {
        for (int redirects = 0; ; redirects++) {
            Response response = request(validate(url));
            if (response.isSuccessful()) {
                return response;
            }
            try (response) {
                switch (response.code()) {
                    case 301, 302, 303, 307, 308 -> {
                        if (redirects == MAX_REDIRECTS) {
                            throw new IOException("Too many redirects (maximum " + MAX_REDIRECTS + ")");
                        }
                        url = redirectTarget(response.request().url(), response.header("Location"));
                    }
                    default -> throw new IOException("HTTP " + response.code());
                }
            }
        }
    }

    private static String redirectTarget(HttpUrl from, String location) throws IOException {
        if (location == null || location.isBlank()) {
            throw new IOException("Redirect response is missing Location");
        }
        URI target;
        try {
            // Preserve the raw authority so validation can still detect mapped IPv6 literals.
            URI reference = URI.create(location);
            if (location.startsWith("?")) {
                // URI.resolve would drop the last path segment for a query-only reference.
                target = URI.create(from.newBuilder().query(null).fragment(null).build() + location);
            } else {
                target = from.uri().resolve(reference);
            }
        } catch (IllegalArgumentException e) {
            throw new IOException("Redirect response has an invalid Location", e);
        }
        if (from.isHttps() && "http".equalsIgnoreCase(target.getScheme())) {
            throw new IOException("HTTPS to HTTP redirect is not allowed");
        }
        return target.toString();
    }

    private Response request(Destination destination) throws IOException {
        // Keep the URL hostname for HTTP and TLS. The connection must reuse the checked IPs.
        OkHttpClient pinnedClient = client.newBuilder().dns(host -> {
            if (!destination.url().host().equalsIgnoreCase(host)) {
                throw new UnknownHostException("Unexpected host for outbound request");
            }
            return destination.addresses();
        }).build();
        return pinnedClient.newCall(new Request.Builder().url(destination.url()).get().build()).execute();
    }

    private Destination validate(String input) throws UnknownHostException {
        URI uri = URI.create(input);
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException("Only HTTP and HTTPS URLs are allowed");
        }
        if (uri.getRawAuthority() == null) {
            throw new IllegalArgumentException("URL must have a host");
        }
        HttpUrl url = HttpUrl.get(input);
        String host = url.host();
        // OkHttp converts IPv4-mapped IPv6 URL literals to IPv4 during parsing.
        if (uri.getHost() != null && uri.getHost().startsWith("[") && !host.contains(":")) {
            throw new IllegalArgumentException("URL points to a prohibited IP address");
        }

        InetAddress literal = host.contains(":") ? InetAddress.getByName(host) : parseIpv4Literal(host);
        List<InetAddress> addresses = literal == null ? List.copyOf(resolver.lookup(host)) : List.of(literal);
        if (addresses.isEmpty() || addresses.stream().anyMatch(PublicUrlClient::isProhibited)) {
            throw new IllegalArgumentException("URL points to a prohibited IP address");
        }
        if (literal instanceof Inet4Address) {
            url = url.newBuilder().host(literal.getHostAddress()).build();
        }
        return new Destination(url, addresses);
    }

    private static boolean isProhibited(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()) {
            return true;
        }
        if (address instanceof Inet4Address) {
            return address.isSiteLocalAddress();
        }
        byte[] bytes = address.getAddress();
        if ((bytes[0] & 0xfe) == 0xfc) {
            return true;
        }
        // A custom resolver may return the mapped address in its original 16-byte form.
        if (bytes[10] != (byte) 0xff || bytes[11] != (byte) 0xff) {
            return false;
        }
        for (int i = 0; i < 10; i++) {
            if (bytes[i] != 0) return false;
        }
        return true;
    }

    private static InetAddress parseIpv4Literal(String host) throws UnknownHostException {
        String literal = host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
        String[] parts = literal.split("\\.", -1);
        if (!IPV4_NUMBER.matcher(parts[parts.length - 1]).matches()) {
            return null;
        }
        if (parts.length > 4) {
            throw new IllegalArgumentException("Invalid numeric IPv4 address");
        }

        long prefix = 0;
        for (int i = 0; i < parts.length - 1; i++) {
            long octet = parseIpv4Number(parts[i]);
            if (octet > 255) {
                throw new IllegalArgumentException("Invalid numeric IPv4 address");
            }
            prefix = (prefix << 8) | octet;
        }
        // In shortened notation the final number occupies all remaining octets.
        int remainingBits = (5 - parts.length) * 8;
        long tail = parseIpv4Number(parts[parts.length - 1]);
        if (tail >= (1L << remainingBits)) {
            throw new IllegalArgumentException("Invalid numeric IPv4 address");
        }
        long address = (prefix << remainingBits) | tail;
        return InetAddress.getByAddress(new byte[]{
                (byte) (address >>> 24), (byte) (address >>> 16), (byte) (address >>> 8), (byte) address
        });
    }

    private static long parseIpv4Number(String part) {
        if (!IPV4_NUMBER.matcher(part).matches()) {
            throw new IllegalArgumentException("Invalid numeric IPv4 address");
        }
        if (part.startsWith("0x") || part.startsWith("0X")) {
            return part.length() == 2 ? 0 : Long.parseLong(part.substring(2), 16);
        }
        return Long.parseLong(part, part.startsWith("0") ? 8 : 10);
    }

    private record Destination(HttpUrl url, List<InetAddress> addresses) {}
}
