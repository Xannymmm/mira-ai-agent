package com.sal.miraaiagent.tools;

import okhttp3.Dns;
import okhttp3.OkHttpClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.net.SocketFactory;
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
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WebScrapingToolOfflineTest {
    private static final String PUBLIC_HOST = "public.example";
    private static final String PUBLIC_URL = "http://" + PUBLIC_HOST + "/";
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
    @ValueSource(strings = {"http://127.0.0.1/", "http://169.254.169.254/", "https://10.0.0.1/"})
    void neitherToolFollowsRedirectsToInternalAddresses(String location) throws Exception {
        String response = "HTTP/1.1 302 Found\r\nLocation: " + location
                + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
        var socketFactory = new InMemorySocketFactory(response);
        InetAddress publicIp = publicIp();
        var client = client(host -> {
            assertThat(host).isEqualTo(PUBLIC_HOST);
            return List.of(publicIp);
        }, socketFactory);
        Path downloads = temporaryDirectory.resolve("download");

        assertThat(new WebScrapingTool(client).scrapeWebPage(PUBLIC_URL)).startsWith("Error").contains("HTTP 302");
        assertThat(new ResourceDownloadTool(client, downloads).downloadResource(PUBLIC_URL, "redirect.txt"))
                .startsWith("Error").contains("HTTP 302");
        assertThat(downloads).doesNotExist();
        assertThat(socketFactory.connections).containsExactly(
                new InetSocketAddress(publicIp, 80), new InetSocketAddress(publicIp, 80));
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

    private static InetAddress publicIp() throws UnknownHostException {
        return InetAddress.getByAddress(new byte[]{8, 8, 8, 8});
    }

    private static final class InMemorySocketFactory extends SocketFactory {
        private final byte[] response;
        private final List<SocketAddress> connections = new ArrayList<>();
        private final List<ByteArrayOutputStream> requests = new ArrayList<>();

        private InMemorySocketFactory(String response) {
            this.response = response.getBytes(StandardCharsets.US_ASCII);
        }

        @Override
        public Socket createSocket() {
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
