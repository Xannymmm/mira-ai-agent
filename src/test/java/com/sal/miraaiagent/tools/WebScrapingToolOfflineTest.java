package com.sal.miraaiagent.tools;

import okhttp3.Dns;
import okhttp3.OkHttpClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.net.SocketFactory;
import javax.net.ssl.SSLPeerUnverifiedException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebScrapingToolOfflineTest {
    private static final String PUBLIC_HOST = "public.example";
    private static final String PUBLIC_URL = "http://" + PUBLIC_HOST + "/";
    private static final String SECURE_HOST = "secure.example";
    private static final String SECURE_URL = "https://" + SECURE_HOST + "/";
    private static final String HTML = "<html><head><title>Offline page</title></head></html>";
    private static final String OK = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=UTF-8\r\n"
            + "Content-Length: " + HTML.length() + "\r\nConnection: close\r\n\r\n" + HTML;
    private static final Dns UNEXPECTED_DNS = host -> {
        throw new AssertionError("Unexpected DNS lookup: " + host);
    };

    @TempDir
    Path temporaryDirectory;

    @ParameterizedTest
    @ValueSource(strings = {
            "http://127.0.0.1/", "http://10.0.0.1/", "http://172.16.0.1/", "http://192.168.0.1/",
            "http://127.255.255.254/", "http://172.31.255.254/", "http://169.254.169.254/", "http://0.0.0.0/",
            "http://[::1]/", "http://[fe80::1]/", "http://[febf::1]/", "http://[fc00::1]/", "http://[fd12::1]/",
            "http://[::ffff:127.0.0.1]/", "http://[::ffff:808:808]/",
            "http://2130706433/", "http://0x7f000001/", "http://0x7f.0.0.1/", "http://0177.0.0.1/",
            "http://127.1/", "http://a@127.0.0.1/", "https://a:pass@192.168.0.1/"
    })
    void rejectsLoopbackAndPrivateAddressesBeforeConnecting(String url) {
        assertBothToolsRejectWithoutConnecting(url, UNEXPECTED_DNS, "prohibited IP address");
    }

    @ParameterizedTest
    @ValueSource(strings = {"file:///etc/hosts", "ftp://public.example/", "gopher://public.example/"})
    void rejectsSchemesOtherThanHttpAndHttps(String url) {
        assertBothToolsRejectWithoutConnecting(url, UNEXPECTED_DNS, "Only HTTP and HTTPS");
    }

    @Test
    void rejectsHostnameIfAnyDnsAnswerIsPrivate() throws Exception {
        InetAddress publicIp = publicIp();
        InetAddress privateIp = InetAddress.getByAddress(new byte[]{10, 0, 0, 1});
        assertBothToolsRejectWithoutConnecting(PUBLIC_URL, host -> {
            assertThat(host).isEqualTo(PUBLIC_HOST);
            return List.of(publicIp, privateIp);
        }, "prohibited IP address");
    }

    @Test
    void rejectsMappedIpv6ReturnedByResolver() throws Exception {
        byte[] bytes = HexFormat.of().parseHex("00000000000000000000ffff08080808");
        Inet6Address mappedIp = Inet6Address.getByAddress(null, bytes, -1);
        assertBothToolsRejectWithoutConnecting(PUBLIC_URL, host -> List.of(mappedIp), "prohibited IP address");
    }

    @Test
    void failsClosedIfDnsDoesNotResolve() {
        assertBothToolsRejectWithoutConnecting(PUBLIC_URL, host -> {
            throw new UnknownHostException("no address");
        }, "no address");
    }

    @Test
    void publicAddressReachesBothToolsUsingOnlyTheCheckedDnsAnswer() throws Exception {
        List<String> lookups = new ArrayList<>();
        var socketFactory = new InMemorySocketFactory(OK);
        InetAddress publicIp = publicIp();
        var client = client(host -> {
            lookups.add(host);
            return List.of(publicIp);
        }, socketFactory);

        assertThat(new WebScrapingTool(client).scrapeWebPage(PUBLIC_URL)).contains("<title>Offline page</title>");
        assertThat(new ResourceDownloadTool(client, temporaryDirectory).downloadResource(PUBLIC_URL, "page.html"))
                .startsWith("Resource downloaded successfully");
        assertThat(temporaryDirectory.resolve("page.html")).hasContent(HTML);
        assertThat(lookups).containsExactly(PUBLIC_HOST, PUBLIC_HOST);
        assertThat(socketFactory.connections).containsExactly(
                new InetSocketAddress(publicIp, 80), new InetSocketAddress(publicIp, 80));
        assertThat(socketFactory.requests).allSatisfy(request ->
                assertThat(request.toString(StandardCharsets.US_ASCII)).contains("Host: " + PUBLIC_HOST + "\r\n"));
    }

    @Test
    void alternatePublicIpUsesSameAddressForValidationAndConnection() throws Exception {
        var socketFactory = new InMemorySocketFactory(OK);
        var tool = new WebScrapingTool(client(UNEXPECTED_DNS, socketFactory));

        assertThat(tool.scrapeWebPage("http://127.0.0.1@0x08080808/")).contains("<title>Offline page</title>");
        assertThat(socketFactory.connections).containsExactly(new InetSocketAddress(publicIp(), 80));
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://127.0.0.1/", "http://169.254.169.254/", "https://10.0.0.1/",
            "//192.168.0.1/"})
    void bothToolsRejectRedirectsToInternalAddresses(String location) throws Exception {
        var socketFactory = new InMemorySocketFactory(redirect(302, location));
        InetAddress publicIp = publicIp();
        var client = client(host -> {
            assertThat(host).isEqualTo(PUBLIC_HOST);
            return List.of(publicIp);
        }, socketFactory);
        Path downloads = temporaryDirectory.resolve("download");

        assertThat(new WebScrapingTool(client).scrapeWebPage(PUBLIC_URL))
                .startsWith("Error").contains("prohibited IP address");
        assertThat(new ResourceDownloadTool(client, downloads).downloadResource(PUBLIC_URL, "redirect.txt"))
                .startsWith("Error").contains("prohibited IP address");
        assertThat(downloads).doesNotExist();
        assertThat(socketFactory.connections).containsExactly(
                new InetSocketAddress(publicIp, 80), new InetSocketAddress(publicIp, 80));
    }

    @Test
    void followsHttpToHttpsAndReturnsFinalContentToBothTools() throws Exception {
        var sockets = new InMemorySocketFactory(redirect(302, SECURE_URL + "final"), OK,
                redirect(302, SECURE_URL + "final"), OK);
        var tls = new InMemoryTls();
        InetAddress httpIp = publicIp();
        InetAddress httpsIp = InetAddress.getByAddress(new byte[]{1, 1, 1, 1});
        List<String> lookups = new ArrayList<>();
        var client = tlsClient(host -> {
            lookups.add(host);
            return switch (host) {
                case PUBLIC_HOST -> List.of(httpIp);
                case SECURE_HOST -> List.of(httpsIp);
                default -> throw new AssertionError("Unexpected DNS lookup: " + host);
            };
        }, sockets, tls);

        assertThat(new WebScrapingTool(client).scrapeWebPage(PUBLIC_URL)).contains("<title>Offline page</title>");
        assertThat(new ResourceDownloadTool(client, temporaryDirectory).downloadResource(PUBLIC_URL, "final.html"))
                .startsWith("Resource downloaded successfully");
        assertThat(temporaryDirectory.resolve("final.html")).hasContent(HTML);
        assertThat(lookups).containsExactly(PUBLIC_HOST, SECURE_HOST, PUBLIC_HOST, SECURE_HOST);
        assertThat(tls.peerHosts()).containsExactly(SECURE_HOST, SECURE_HOST);
        assertThat(sockets.connections).containsExactly(new InetSocketAddress(httpIp, 80),
                new InetSocketAddress(httpsIp, 443), new InetSocketAddress(httpIp, 80),
                new InetSocketAddress(httpsIp, 443));
    }

    @ParameterizedTest
    @ValueSource(ints = {301, 302, 303, 307, 308})
    void followsRelativeRedirectUsingGet(int status) throws Exception {
        var sockets = new InMemorySocketFactory(redirect(status, "../final"), OK);
        InetAddress publicIp = publicIp();
        List<String> lookups = new ArrayList<>();
        var client = client(host -> {
            lookups.add(host);
            return List.of(publicIp);
        }, sockets);

        try (var response = client.get(PUBLIC_URL + "pages/start")) {
            assertThat(response.body().string()).isEqualTo(HTML);
        }
        assertThat(lookups).containsExactly(PUBLIC_HOST, PUBLIC_HOST);
        assertThat(sockets.requests.get(0).toString(StandardCharsets.US_ASCII)).startsWith("GET /pages/start ");
        assertThat(sockets.requests.get(1).toString(StandardCharsets.US_ASCII)).startsWith("GET /final ");
    }

    @Test
    void allowsExactlyThreeRedirectsAndPreservesPathForQueryOnlyLocation() throws Exception {
        var sockets = new InMemorySocketFactory(
                redirect(301, "/one"), redirect(307, "/two/final"), redirect(308, "?ready=1"), OK);
        var client = client(host -> List.of(publicIp()), sockets);

        try (var response = client.get(PUBLIC_URL)) {
            assertThat(response.body().string()).isEqualTo(HTML);
        }
        assertThat(sockets.requests.getLast().toString(StandardCharsets.US_ASCII))
                .startsWith("GET /two/final?ready=1 ");
    }

    @Test
    void rejectsMoreThanThreeRedirectsBeforeConnectingToFourthTarget() throws Exception {
        var sockets = new InMemorySocketFactory(
                redirect(301, "/one"), redirect(302, "/two"), redirect(303, "/three"), redirect(308, "/four"));
        var client = client(host -> List.of(publicIp()), sockets);

        assertThatThrownBy(() -> client.get(PUBLIC_URL)).isInstanceOf(java.io.IOException.class)
                .hasMessage("Too many redirects (maximum 3)");
        assertThat(sockets.connections).hasSize(4);
        assertThat(sockets.requests.getLast().toString(StandardCharsets.US_ASCII)).startsWith("GET /three ");
    }

    @Test
    void rejectsHttpsToHttpBeforeResolvingOrConnectingToTarget() throws Exception {
        var sockets = new InMemorySocketFactory(redirect(302, PUBLIC_URL));
        var client = tlsClient(host -> {
            assertThat(host).isEqualTo(SECURE_HOST);
            return List.of(publicIp());
        }, sockets, new InMemoryTls());

        assertThatThrownBy(() -> client.get(SECURE_URL)).isInstanceOf(java.io.IOException.class)
                .hasMessage("HTTPS to HTTP redirect is not allowed");
        assertThat(sockets.connections).containsExactly(new InetSocketAddress(publicIp(), 443));
    }

    @Test
    void rejectsRedirectHostnameWithMixedPublicAndPrivateDnsAnswers() throws Exception {
        var sockets = new InMemorySocketFactory(redirect(302, "https://mixed.example/final"));
        var client = client(host -> switch (host) {
            case PUBLIC_HOST -> List.of(publicIp());
            case "mixed.example" -> List.of(publicIp(), InetAddress.getByAddress(new byte[]{10, 0, 0, 1}));
            default -> throw new AssertionError("Unexpected DNS lookup: " + host);
        }, sockets);

        assertThatThrownBy(() -> client.get(PUBLIC_URL)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("prohibited IP address");
        assertThat(sockets.connections).containsExactly(new InetSocketAddress(publicIp(), 80));
    }

    @Test
    void rejectsTrustedCertificateForDifferentHostnameBeforeSendingHttp() throws Exception {
        var sockets = new InMemorySocketFactory(OK);
        var tls = new InMemoryTls();
        var client = tlsClient(host -> List.of(publicIp()), sockets, tls);

        assertThatThrownBy(() -> client.get("https://wrong.example/"))
                .isInstanceOf(SSLPeerUnverifiedException.class).hasMessageContaining("wrong.example");
        assertThat(tls.peerHosts()).containsExactly("wrong.example");
        assertThat(sockets.connections).containsExactly(new InetSocketAddress(publicIp(), 443));
        assertThat(sockets.requests).singleElement().satisfies(request -> assertThat(request.size()).isZero());
    }

    private static String redirect(int status, String location) {
        return "HTTP/1.1 " + status + " Redirect\r\nLocation: " + location
                + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
    }

    private void assertBothToolsRejectWithoutConnecting(String url, Dns resolver, String reason) {
        var socketFactory = new InMemorySocketFactory(OK);
        var client = client(resolver, socketFactory);
        Path downloads = temporaryDirectory.resolve("download");

        assertThat(new WebScrapingTool(client).scrapeWebPage(url)).startsWith("Error").contains(reason);
        assertThat(new ResourceDownloadTool(client, downloads).downloadResource(url, "blocked.txt"))
                .startsWith("Error").contains(reason);
        assertThat(socketFactory.connections).isEmpty();
        assertThat(downloads).doesNotExist();
    }

    private static PublicUrlClient client(Dns resolver, SocketFactory sockets) {
        return new PublicUrlClient(resolver, new OkHttpClient.Builder().socketFactory(sockets));
    }

    private static PublicUrlClient tlsClient(Dns resolver, SocketFactory sockets, InMemoryTls tls) {
        return new PublicUrlClient(resolver, new OkHttpClient.Builder()
                .socketFactory(sockets).sslSocketFactory(tls, tls.trustManager()));
    }

    private static InetAddress publicIp() throws UnknownHostException {
        return InetAddress.getByAddress(new byte[]{8, 8, 8, 8});
    }

    private static final class InMemorySocketFactory extends SocketFactory {
        private final List<byte[]> responses;
        private final List<SocketAddress> connections = new ArrayList<>();
        private final List<ByteArrayOutputStream> requests = new ArrayList<>();

        private InMemorySocketFactory(String... responses) {
            this.responses = Arrays.stream(responses).map(response -> response.getBytes(StandardCharsets.US_ASCII))
                    .toList();
        }

        @Override
        public Socket createSocket() {
            byte[] response = responses.get(responses.size() == 1 ? 0 : requests.size());
            var input = new ByteArrayInputStream(response);
            var output = new ByteArrayOutputStream();
            requests.add(output);
            return new Socket() {
                @Override
                public void connect(SocketAddress address, int timeout) {
                    connections.add(address);
                }

                @Override
                public InputStream getInputStream() {
                    return input;
                }

                @Override
                public OutputStream getOutputStream() {
                    return output;
                }

                @Override
                public void setSoTimeout(int timeout) {}
            };
        }

        @Override
        public Socket createSocket(String host, int port) {
            throw new AssertionError("Expected an unconnected socket");
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort) {
            throw new AssertionError("Expected an unconnected socket");
        }

        @Override
        public Socket createSocket(InetAddress host, int port) {
            throw new AssertionError("Expected an unconnected socket");
        }

        @Override
        public Socket createSocket(InetAddress host, int port, InetAddress localHost, int localPort) {
            throw new AssertionError("Expected an unconnected socket");
        }
    }
}
