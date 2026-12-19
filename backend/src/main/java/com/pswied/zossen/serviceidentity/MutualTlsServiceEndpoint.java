package com.pswied.zossen.serviceidentity;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpsExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import com.sun.net.httpserver.HttpExchange;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.security.cert.X509Certificate;
import java.util.Map;

@Component
public class MutualTlsServiceEndpoint {

    private final ServiceCertificateManager certificateManager;
    private final ObjectMapper objectMapper;
    private final String bindAddress;
    private final int configuredPort;
    private HttpsServer server;

    public MutualTlsServiceEndpoint(ServiceCertificateManager certificateManager,
                                   ObjectMapper objectMapper,
                                   @Value("${zossen.mtls.bind-address:127.0.0.1}") String bindAddress,
                                   @Value("${zossen.mtls.port:8443}") int port) {
        this.certificateManager = certificateManager;
        this.objectMapper = objectMapper;
        this.bindAddress = bindAddress;
        this.configuredPort = port;
    }

    @PostConstruct
    public void start() {
        try {
            SSLContext sslContext = certificateManager.serverSslContext();
            server = HttpsServer.create(new InetSocketAddress(bindAddress, configuredPort), 0);
            server.setHttpsConfigurator(new HttpsConfigurator(sslContext) {
                @Override
                public void configure(com.sun.net.httpserver.HttpsParameters parameters) {
                    SSLParameters sslParameters = sslContext.getDefaultSSLParameters();
                    sslParameters.setNeedClientAuth(true);
                    parameters.setSSLParameters(sslParameters);
                }
            });
            server.createContext("/identity", this::handleIdentityRequest);
            server.start();
        } catch (Exception exception) {
            throw new IllegalStateException("Could not start the local mutual TLS endpoint", exception);
        }
    }

    @PreDestroy
    public void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    public int port() {
        return server == null ? configuredPort : server.getAddress().getPort();
    }

    private void handleIdentityRequest(HttpExchange httpExchange) throws IOException {
        if (!(httpExchange instanceof HttpsExchange exchange)) {
            httpExchange.sendResponseHeaders(400, -1);
            httpExchange.close();
            return;
        }
        if (!"GET".equals(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(405, -1);
            exchange.close();
            return;
        }
        X509Certificate clientCertificate;
        try {
            clientCertificate = (X509Certificate) exchange.getSSLSession().getPeerCertificates()[0];
        } catch (javax.net.ssl.SSLPeerUnverifiedException exception) {
            exchange.sendResponseHeaders(401, -1);
            exchange.close();
            return;
        }
        Map<String, String> response = Map.of(
                "status", "ALLOW",
                "service", clientCertificate.getSubjectX500Principal().getName(),
                "certificateSerial", clientCertificate.getSerialNumber().toString(16).toUpperCase(java.util.Locale.ROOT));
        byte[] body = objectMapper.writeValueAsBytes(response);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, body.length);
        try (var output = exchange.getResponseBody()) {
            output.write(body);
        } finally {
            exchange.close();
        }
    }
}
