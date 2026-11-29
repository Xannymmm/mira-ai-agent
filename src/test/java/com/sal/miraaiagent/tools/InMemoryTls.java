package com.sal.miraaiagent.tools;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Proxy;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

/** Simulates the TLS session over the test's in-memory TCP socket, keeping OkHttp's hostname verifier. */
final class InMemoryTls extends SSLSocketFactory {
    private static final String PROTOCOL = "TLSv1.3";
    private static final String CIPHER = "TLS_AES_128_GCM_SHA256";
    // Only the public certificate for a synthetic peer is embedded in the test.
    private static final String CERTIFICATE = """
            -----BEGIN CERTIFICATE-----
            MIIBpDCCASqgAwIBAgIJANNdNvhc1J/7MAoGCCqGSM49BAMDMBkxFzAVBgNVBAMT
            DnNlY3VyZS5leGFtcGxlMCAXDTE5MTIzMTE2MDAwMFoYDzIxMTkxMjA3MTYwMDAw
            WjAZMRcwFQYDVQQDEw5zZWN1cmUuZXhhbXBsZTB2MBAGByqGSM49AgEGBSuBBAAi
            A2IABKsqtGHJMQZuno527jdLWRJZY0pyJndkAsVLCp8ZyGLPrF/h7rZb040srY34
            Ii8XIuO6GQg5K4x6pBKU8fU0o6dUQQDQaveTQUxCAhiXx6ZW1AxyeCv0HSLriQHf
            FeSmxqM8MDowHQYDVR0OBBYEFHEpw6C2hQCvCZwLHdoYHf3RNpl8MBkGA1UdEQQS
            MBCCDnNlY3VyZS5leGFtcGxlMAoGCCqGSM49BAMDA2gAMGUCMHHMIPlfRgRa4gZu
            uTRRQ+Ukxt+vCoWMYugjqj4J7Zl85/fll4LsRX+RQ1WZBV04JAIxALPe2wTkcdlQ
            1SEyBZmgj8hgHGeyc8Wr9jYRxHvXINj7gW12lXPwAQWP+6Uit0LZKg==
            -----END CERTIFICATE-----
            """;

    private final X509Certificate certificate;
    private final X509TrustManager trustManager;
    private final List<String> peerHosts = new ArrayList<>();

    InMemoryTls() throws GeneralSecurityException, IOException {
        var bytes = new ByteArrayInputStream(CERTIFICATE.getBytes(StandardCharsets.US_ASCII));
        certificate = (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(bytes);
        KeyStore trust = KeyStore.getInstance(KeyStore.getDefaultType());
        trust.load(null, null);
        trust.setCertificateEntry("in-memory-peer", certificate);
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init(trust);
        trustManager = (X509TrustManager) factory.getTrustManagers()[0];
    }

    X509TrustManager trustManager() {
        return trustManager;
    }

    List<String> peerHosts() {
        return peerHosts;
    }

    @Override
    public Socket createSocket(Socket transport, String host, int port, boolean autoClose) throws IOException {
        peerHosts.add(host);
        // Use a JSSE socket for TLS settings only. Its handshake and I/O are never invoked.
        SSLSocket settings = (SSLSocket) defaultFactory().createSocket();
        SSLSession session = (SSLSession) Proxy.newProxyInstance(SSLSession.class.getClassLoader(),
                new Class<?>[]{SSLSession.class}, (proxy, method, arguments) -> switch (method.getName()) {
                    case "getProtocol" -> PROTOCOL;
                    case "getCipherSuite" -> CIPHER;
                    case "getPeerCertificates" -> new X509Certificate[]{certificate};
                    case "getLocalCertificates" -> null;
                    case "getPeerHost" -> host;
                    default -> throw new AssertionError("Unexpected TLS session call: " + method.getName());
                });
        return new SSLSocket() {
            @Override public void startHandshake() throws IOException {
                try {
                    trustManager.checkServerTrusted(new X509Certificate[]{certificate}, "ECDHE_ECDSA");
                } catch (GeneralSecurityException e) {
                    throw new IOException(e);
                }
            }
            @Override public SSLSession getSession() { return session; }
            @Override public InputStream getInputStream() throws IOException { return transport.getInputStream(); }
            @Override public OutputStream getOutputStream() throws IOException { return transport.getOutputStream(); }
            @Override public void close() throws IOException {
                try (settings) { transport.close(); }
            }
            @Override public String[] getSupportedCipherSuites() { return settings.getSupportedCipherSuites(); }
            @Override public String[] getEnabledCipherSuites() { return settings.getEnabledCipherSuites(); }
            @Override public void setEnabledCipherSuites(String[] suites) { settings.setEnabledCipherSuites(suites); }
            @Override public String[] getSupportedProtocols() { return settings.getSupportedProtocols(); }
            @Override public String[] getEnabledProtocols() { return settings.getEnabledProtocols(); }
            @Override public void setEnabledProtocols(String[] protocols) { settings.setEnabledProtocols(protocols); }
            @Override public void setUseClientMode(boolean mode) { settings.setUseClientMode(mode); }
            @Override public boolean getUseClientMode() { return settings.getUseClientMode(); }
            @Override public void setNeedClientAuth(boolean need) { settings.setNeedClientAuth(need); }
            @Override public boolean getNeedClientAuth() { return settings.getNeedClientAuth(); }
            @Override public void setWantClientAuth(boolean want) { settings.setWantClientAuth(want); }
            @Override public boolean getWantClientAuth() { return settings.getWantClientAuth(); }
            @Override public void setEnableSessionCreation(boolean enable) { settings.setEnableSessionCreation(enable); }
            @Override public boolean getEnableSessionCreation() { return settings.getEnableSessionCreation(); }
            @Override public String getApplicationProtocol() { return ""; }
            @Override public void addHandshakeCompletedListener(javax.net.ssl.HandshakeCompletedListener listener) {
                throw new AssertionError("Unexpected handshake listener");
            }
            @Override public void removeHandshakeCompletedListener(javax.net.ssl.HandshakeCompletedListener listener) {
                throw new AssertionError("Unexpected handshake listener");
            }
        };
    }

    private static SSLSocketFactory defaultFactory() throws IOException {
        try {
            return SSLContext.getDefault().getSocketFactory();
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
    }

    @Override public String[] getDefaultCipherSuites() { return new String[]{CIPHER}; }
    @Override public String[] getSupportedCipherSuites() { return getDefaultCipherSuites(); }
    @Override public Socket createSocket(String host, int port) { throw new AssertionError("Expected layered socket"); }
    @Override public Socket createSocket(InetAddress host, int port) { throw new AssertionError("Expected layered socket"); }
    @Override public Socket createSocket(String host, int port, InetAddress local, int localPort) {
        throw new AssertionError("Expected layered socket");
    }
    @Override public Socket createSocket(InetAddress host, int port, InetAddress local, int localPort) {
        throw new AssertionError("Expected layered socket");
    }
}
