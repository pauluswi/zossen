package com.pswied.zossen.serviceidentity;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;
import java.io.IOException;
import java.math.BigInteger;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class ServiceCertificateManager {

    private static final String CA_ALIAS = "zossen-local-ca";
    private static final String SERVER_IDENTITY = "zossen-mtls-gateway";
    private static final String SIMULATION_IDENTITY = "security-lab-service";
    private static final Set<String> SERVICE_IDENTITIES =
            Set.of("payment-service", "account-service", "fraud-service", "audit-service");

    private final ObjectMapper objectMapper;
    private final String storePassword;
    private final Path directory;
    private final Map<String, CertificateRecord> certificates = new ConcurrentHashMap<>();

    public ServiceCertificateManager(ObjectMapper objectMapper,
                                     @Value("${zossen.certificates.directory:${user.home}/.cache/zossen/certificates}")
                                     String directory,
                                     @Value("${zossen.certificates.store-password:zossen-demo-only}")
                                     String storePassword) {
        this.objectMapper = objectMapper;
        this.directory = Path.of(directory);
        this.storePassword = storePassword;
    }

    @PostConstruct
    public synchronized void initialize() throws Exception {
        Files.createDirectories(directory);
        restrictDirectoryPermissions();
        ensureCertificateAuthority();
        loadRegistry();
        for (String identity : SERVICE_IDENTITIES) {
            ensureActiveCertificate(identity, false);
        }
        ensureActiveCertificate(SERVER_IDENTITY, true);
        persistRegistry();
    }

    public synchronized List<CertificateRecord> listCertificates() {
        return certificates.values().stream()
                .map(this::withCurrentStatus)
                .sorted(java.util.Comparator.comparing(CertificateRecord::issuedAt).reversed())
                .toList();
    }

    public synchronized CertificateRecord findCertificate(String serialNumber) {
        CertificateRecord record = certificates.get(normalizeSerial(serialNumber));
        if (record == null) {
            throw new CertificateNotFoundException("Certificate not found");
        }
        return withCurrentStatus(record);
    }

    public synchronized CertificateRecord issueCertificate(String serviceName, int validityDays) throws Exception {
        validateServiceName(serviceName);
        validateValidityDays(validityDays);
        boolean alreadyActive = certificates.values().stream()
                .filter(record -> record.serviceName().equals(serviceName))
                .map(this::withCurrentStatus)
                .anyMatch(record -> "ACTIVE".equals(record.status()));
        if (alreadyActive) {
            throw new CertificateConflictException("An active certificate already exists; use rotation instead");
        }
        CertificateRecord record = generateCertificate(serviceName, validityDays, false);
        certificates.put(record.serialNumber(), record);
        persistRegistry();
        return withCurrentStatus(record);
    }

    public synchronized CertificateRecord rotateCertificate(String serviceName, int validityDays) throws Exception {
        validateServiceName(serviceName);
        validateValidityDays(validityDays);
        CertificateRecord replacement = generateCertificate(serviceName, validityDays, false);
        certificates.replaceAll((serial, record) -> record.serviceName().equals(serviceName) &&
                "ACTIVE".equals(withCurrentStatus(record).status())
                ? record.withStatus("SUPERSEDED", "Rotated to " + replacement.serialNumber())
                : record);
        certificates.put(replacement.serialNumber(), replacement);
        persistRegistry();
        return withCurrentStatus(replacement);
    }

    public synchronized CertificateRecord revokeCertificate(String serialNumber, String reason) throws IOException {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("A revocation reason is required");
        }
        String normalizedSerial = normalizeSerial(serialNumber);
        CertificateRecord record = certificates.get(normalizedSerial);
        if (record == null) {
            throw new CertificateNotFoundException("Certificate not found");
        }
        if (!"ACTIVE".equals(withCurrentStatus(record).status())) {
            throw new CertificateConflictException("Only an active certificate can be revoked");
        }
        CertificateRecord revoked = record.withStatus("REVOKED", reason.trim());
        certificates.put(normalizedSerial, revoked);
        persistRegistry();
        return withCurrentStatus(revoked);
    }

    public SSLContext serverSslContext() throws Exception {
        CertificateRecord serverCertificate = certificates.values().stream()
                .filter(record -> SERVER_IDENTITY.equals(record.serviceName()))
                .filter(record -> "ACTIVE".equals(withCurrentStatus(record).status()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("The mTLS server certificate is unavailable"));
        KeyManager[] keyManagers = keyManagers(Path.of(serverCertificate.keyStorePath()));
        TrustManager[] trustManagers = trustManagers();
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(keyManagers, trustManagers, null);
        return context;
    }

    public SSLContext clientSslContext(String serviceName) throws Exception {
        validateServiceName(serviceName);
        CertificateRecord record = certificates.values().stream()
                .filter(item -> item.serviceName().equals(serviceName))
                .filter(item -> "ACTIVE".equals(withCurrentStatus(item).status()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No active certificate for " + serviceName));
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(keyManagers(Path.of(record.keyStorePath())), trustManagers(), null);
        return context;
    }

    public SSLContext clientSslContextForSerial(String serialNumber) throws Exception {
        CertificateRecord record = certificates.get(normalizeSerial(serialNumber));
        if (record == null) {
            throw new IllegalArgumentException("Certificate not found");
        }
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(keyManagers(Path.of(record.keyStorePath())), trustManagers(), null);
        return context;
    }

    public SSLContext clientSslContextWithoutCertificate() throws Exception {
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, trustManagers(), null);
        return context;
    }

    public SimulationTlsClient createSimulationTlsClient(String scenario) throws Exception {
        if ("mtls-trusted-certificate".equals(scenario)) {
            return new SimulationTlsClient(clientSslContext("payment-service"), null, null);
        }

        Path simulationDirectory = Files.createTempDirectory(directory, "simulation-");
        Path keyStore = simulationDirectory.resolve("client.p12");
        String serialNumber = null;
        try {
            if ("mtls-unknown-ca".equals(scenario)) {
                runKeytool(
                        "-genkeypair", "-alias", "unknown-ca-client",
                        "-keyalg", "RSA", "-keysize", "2048",
                        "-dname", "CN=unknown-service",
                        "-ext", "KU=digitalSignature,keyEncipherment",
                        "-ext", "EKU=clientAuth",
                        "-validity", "365",
                        "-storetype", "PKCS12", "-keystore", keyStore.toString(),
                        "-storepass:env", "ZOSSEN_KEYSTORE_PASSWORD",
                        "-keypass:env", "ZOSSEN_KEYSTORE_PASSWORD", "-noprompt");
            } else {
                boolean expired = "mtls-expired-certificate".equals(scenario);
                boolean identityMismatch = "mtls-identity-mismatch".equals(scenario);
                boolean revoked = "mtls-revoked-certificate".equals(scenario);
                if (!expired && !identityMismatch && !revoked) {
                    throw new IllegalArgumentException("Unknown service identity simulation");
                }
                String startDate = expired
                        ? LocalDateTime.now().minusDays(3)
                                .format(DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss"))
                        : null;
                CertificateRecord record = generateCertificate(SIMULATION_IDENTITY,
                        expired ? 1 : 365, false, keyStore,
                        identityMismatch ? "different-service" : SIMULATION_IDENTITY, startDate);
                serialNumber = record.serialNumber();
                if (revoked) {
                    record = record.withStatus("REVOKED", "Revoked by security simulation");
                }
                certificates.put(serialNumber, record);
            }

            SSLContext context = SSLContext.getInstance("TLS");
            context.init(keyManagers(keyStore), trustManagers(), null);
            return new SimulationTlsClient(context, serialNumber, simulationDirectory);
        } catch (Exception exception) {
            if (serialNumber != null) {
                certificates.remove(serialNumber);
            }
            deleteSimulationDirectory(simulationDirectory);
            throw exception;
        }
    }

    public String certificateAuthorityPem() throws IOException {
        return Files.readString(directory.resolve("ca.pem"), StandardCharsets.US_ASCII);
    }

    public void validateClientCertificate(X509Certificate certificate) throws CertificateException {
        certificate.checkValidity();
        String serial = certificate.getSerialNumber().toString(16).toUpperCase(Locale.ROOT);
        CertificateRecord record = certificates.get(serial);
        if (record == null || !(SERVICE_IDENTITIES.contains(record.serviceName()) ||
                SIMULATION_IDENTITY.equals(record.serviceName()))) {
            throw new CertificateException("Client certificate is not registered to a known service identity");
        }
        if (!"ACTIVE".equals(withCurrentStatus(record).status())) {
            throw new CertificateException("Client certificate is revoked, expired, or superseded");
        }
        if (!record.serviceName().equals(commonName(certificate))) {
            throw new CertificateException("Certificate subject does not match its registered service identity");
        }
    }

    private void ensureCertificateAuthority() throws Exception {
        Path caStore = caKeyStorePath();
        Path caCertificate = directory.resolve("ca.pem");
        boolean creatingCa = !Files.exists(caStore);
        if (creatingCa) {
            runKeytool(
                    "-genkeypair", "-alias", CA_ALIAS,
                    "-keyalg", "RSA", "-keysize", "3072",
                    "-dname", "CN=Zossen Local Mock CA",
                    "-ext", "BC=ca:true",
                    "-ext", "KU=keyCertSign,cRLSign",
                    "-validity", "3650",
                    "-storetype", "PKCS12", "-keystore", caStore.toString(),
                    "-storepass:env", "ZOSSEN_KEYSTORE_PASSWORD",
                    "-keypass:env", "ZOSSEN_KEYSTORE_PASSWORD",
                    "-noprompt");
            restrictFilePermissions(caStore);
        }
        if (!Files.exists(caCertificate) || creatingCa) {
            runKeytool(
                    "-exportcert", "-rfc", "-alias", CA_ALIAS,
                    "-keystore", caStore.toString(),
                    "-storepass:env", "ZOSSEN_KEYSTORE_PASSWORD",
                    "-file", caCertificate.toString());
            restrictFilePermissions(caCertificate);
        }
        Path trustStore = trustStorePath();
        if (creatingCa) {
            Files.deleteIfExists(trustStore);
        }
        if (!Files.exists(trustStore)) {
            runKeytool(
                    "-importcert", "-noprompt", "-alias", CA_ALIAS,
                    "-file", caCertificate.toString(),
                    "-storetype", "PKCS12", "-keystore", trustStore.toString(),
                    "-storepass:env", "ZOSSEN_KEYSTORE_PASSWORD");
            restrictFilePermissions(trustStore);
        }
    }

    private void ensureActiveCertificate(String serviceName, boolean serverCertificate) throws Exception {
        boolean exists = certificates.values().stream()
                .filter(record -> record.serviceName().equals(serviceName))
                .map(this::withCurrentStatus)
                .anyMatch(record -> "ACTIVE".equals(record.status()));
        if (!exists) {
            CertificateRecord record = generateCertificate(serviceName, 365, serverCertificate);
            certificates.put(record.serialNumber(), record);
        }
    }

    private CertificateRecord generateCertificate(String serviceName, int validityDays,
                                                  boolean serverCertificate) throws Exception {
        int generation = certificates.values().stream()
                .filter(record -> record.serviceName().equals(serviceName))
                .mapToInt(CertificateRecord::generation)
                .max()
                .orElse(0) + 1;
        Path keyStore = directory.resolve(serviceName + "-" + generation + ".p12");
        return generateCertificate(serviceName, generation, validityDays, serverCertificate,
                keyStore, serviceName, null);
    }

    private CertificateRecord generateCertificate(String serviceName, int validityDays,
                                                  boolean serverCertificate, Path keyStore,
                                                  String commonName, String startDate) throws Exception {
        int generation = certificates.values().stream()
                .filter(record -> record.serviceName().equals(serviceName))
                .mapToInt(CertificateRecord::generation)
                .max()
                .orElse(0) + 1;
        return generateCertificate(serviceName, generation, validityDays, serverCertificate,
                keyStore, commonName, startDate);
    }

    private CertificateRecord generateCertificate(String serviceName, int generation, int validityDays,
                                                  boolean serverCertificate, Path keyStore,
                                                  String commonName, String startDate) throws Exception {
        Path workDirectory = Files.createTempDirectory(directory, "certificate-");
        Path requestFile = workDirectory.resolve("request.csr");
        Path signedCertificate = workDirectory.resolve("signed.cer");
        try {
            List<String> generateArgs = new ArrayList<>(List.of(
                    "-genkeypair", "-alias", serviceName,
                    "-keyalg", "RSA", "-keysize", "2048",
                    "-dname", "CN=" + commonName,
                    "-validity", Integer.toString(validityDays),
                    "-storetype", "PKCS12", "-keystore", keyStore.toString(),
                    "-storepass:env", "ZOSSEN_KEYSTORE_PASSWORD",
                    "-keypass:env", "ZOSSEN_KEYSTORE_PASSWORD",
                    "-noprompt"));
            generateArgs.add("-ext");
            generateArgs.add("KU=digitalSignature,keyEncipherment");
            generateArgs.add("-ext");
            generateArgs.add(serverCertificate ? "EKU=serverAuth" : "EKU=clientAuth");
            if (serverCertificate) {
                generateArgs.add("-ext");
                generateArgs.add("SAN=dns:localhost,ip:127.0.0.1");
            }
            runKeytool(generateArgs.toArray(String[]::new));
            runKeytool(
                    "-certreq", "-alias", serviceName,
                    "-keystore", keyStore.toString(),
                    "-storepass:env", "ZOSSEN_KEYSTORE_PASSWORD",
                    "-file", requestFile.toString());
            List<String> signArgs = new ArrayList<>(List.of(
                    "-gencert", "-alias", CA_ALIAS,
                    "-keystore", caKeyStorePath().toString(),
                    "-storepass:env", "ZOSSEN_KEYSTORE_PASSWORD",
                    "-infile", requestFile.toString(),
                    "-outfile", signedCertificate.toString(),
                    "-validity", Integer.toString(validityDays),
                    "-ext", "KU=digitalSignature,keyEncipherment",
                    "-ext", serverCertificate ? "EKU=serverAuth" : "EKU=clientAuth"));
            if (startDate != null) {
                signArgs.add("-startdate");
                signArgs.add(startDate);
            }
            if (serverCertificate) {
                signArgs.add("-ext");
                signArgs.add("SAN=dns:localhost,ip:127.0.0.1");
            }
            runKeytool(signArgs.toArray(String[]::new));
            runKeytool(
                    "-importcert", "-noprompt", "-alias", CA_ALIAS,
                    "-file", directory.resolve("ca.pem").toString(),
                    "-keystore", keyStore.toString(),
                    "-storepass:env", "ZOSSEN_KEYSTORE_PASSWORD");
            runKeytool(
                    "-importcert", "-noprompt", "-alias", serviceName,
                    "-file", signedCertificate.toString(),
                    "-keystore", keyStore.toString(),
                    "-storepass:env", "ZOSSEN_KEYSTORE_PASSWORD");
            X509Certificate certificate = readCertificate(signedCertificate);
            restrictFilePermissions(keyStore);
            return new CertificateRecord(serviceName,
                    certificate.getSerialNumber().toString(16).toUpperCase(Locale.ROOT),
                    generation, Instant.now(), certificate.getNotAfter().toInstant(),
                    "ACTIVE", null, keyStore.toString());
        } finally {
            Files.deleteIfExists(requestFile);
            Files.deleteIfExists(signedCertificate);
            Files.deleteIfExists(workDirectory);
        }
    }

    private void deleteSimulationDirectory(Path simulationDirectory) throws IOException {
        if (simulationDirectory == null) {
            return;
        }
        try (var files = Files.list(simulationDirectory)) {
            for (Path file : files.toList()) {
                Files.deleteIfExists(file);
            }
        }
        Files.deleteIfExists(simulationDirectory);
    }

    private TrustManager[] trustManagers() throws Exception {
        KeyStore trustStore = KeyStore.getInstance("PKCS12");
        try (var input = Files.newInputStream(trustStorePath())) {
            trustStore.load(input, storePassword.toCharArray());
        }
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init(trustStore);
        X509ExtendedTrustManager delegate = java.util.Arrays.stream(factory.getTrustManagers())
                .filter(X509ExtendedTrustManager.class::isInstance)
                .map(X509ExtendedTrustManager.class::cast)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No X.509 trust manager is available"));
        return new TrustManager[]{new RegistryTrustManager(delegate, this)};
    }

    private KeyManager[] keyManagers(Path keyStorePath) throws Exception {
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (var input = Files.newInputStream(keyStorePath)) {
            keyStore.load(input, storePassword.toCharArray());
        }
        KeyManagerFactory factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        factory.init(keyStore, storePassword.toCharArray());
        return factory.getKeyManagers();
    }

    private void loadRegistry() throws IOException {
        Path registryFile = registryPath();
        if (!Files.exists(registryFile)) {
            return;
        }
        List<CertificateRecord> records = objectMapper.readValue(registryFile.toFile(),
                new TypeReference<>() {
                });
        records.forEach(record -> certificates.put(record.serialNumber(), record));
    }

    private void persistRegistry() throws IOException {
        Path registryFile = registryPath();
        objectMapper.writeValue(registryFile.toFile(), certificates.values().stream().toList());
        restrictFilePermissions(registryFile);
    }

    private CertificateRecord withCurrentStatus(CertificateRecord record) {
        if ("ACTIVE".equals(record.status()) && record.expiresAt().isBefore(Instant.now())) {
            return record.withStatus("EXPIRED", null);
        }
        return record;
    }

    private void runKeytool(String... arguments) throws Exception {
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "keytool").toString());
        command.addAll(List.of(arguments));
        ProcessBuilder processBuilder = new ProcessBuilder(command).redirectErrorStream(true);
        processBuilder.environment().put("ZOSSEN_KEYSTORE_PASSWORD", storePassword);
        Process process = processBuilder.start();
        String output;
        try (var input = process.getInputStream()) {
            output = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        int exitCode = process.waitFor();
        if (exitCode != 0) {
            throw new IllegalStateException("Local certificate operation failed: " + output.trim());
        }
    }

    private X509Certificate readCertificate(Path certificatePath) throws Exception {
        CertificateFactory factory = CertificateFactory.getInstance("X.509");
        try (var input = Files.newInputStream(certificatePath)) {
            return (X509Certificate) factory.generateCertificate(input);
        }
    }

    private String commonName(X509Certificate certificate) throws CertificateException {
        try {
            javax.naming.ldap.LdapName subject =
                    new javax.naming.ldap.LdapName(certificate.getSubjectX500Principal().getName());
            return subject.getRdns().stream()
                    .filter(rdn -> "CN".equalsIgnoreCase(rdn.getType()))
                    .map(rdn -> String.valueOf(rdn.getValue()))
                    .findFirst()
                    .orElseThrow(() -> new CertificateException("Certificate subject has no common name"));
        } catch (javax.naming.InvalidNameException exception) {
            throw new CertificateException("Certificate subject is invalid", exception);
        }
    }

    private void validateServiceName(String serviceName) {
        if (!SERVICE_IDENTITIES.contains(serviceName)) {
            throw new IllegalArgumentException("Unsupported service identity");
        }
    }

    private void validateValidityDays(int validityDays) {
        if (validityDays < 1 || validityDays > 3650) {
            throw new IllegalArgumentException("Certificate validity must be between 1 and 3650 days");
        }
    }

    private String normalizeSerial(String serialNumber) {
        if (serialNumber == null || !serialNumber.matches("(?i)[0-9a-f]+")) {
            throw new IllegalArgumentException("Certificate serial number is invalid");
        }
        return new BigInteger(serialNumber, 16).toString(16).toUpperCase(Locale.ROOT);
    }

    private Path caKeyStorePath() {
        return directory.resolve("ca.p12");
    }

    private Path trustStorePath() {
        return directory.resolve("trust.p12");
    }

    private Path registryPath() {
        return directory.resolve("registry.json");
    }

    private void restrictDirectoryPermissions() throws IOException {
        restrictPermissions(directory, EnumSet.of(PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE));
    }

    private void restrictFilePermissions(Path file) throws IOException {
        restrictPermissions(file, EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
    }

    private void restrictPermissions(Path path, Set<PosixFilePermission> permissions) throws IOException {
        try {
            Files.setPosixFilePermissions(path, permissions);
        } catch (UnsupportedOperationException ignored) {
            // The local showcase can still run on filesystems without POSIX permission support.
        }
    }

    public record CertificateRecord(String serviceName, String serialNumber, int generation,
                                    Instant issuedAt, Instant expiresAt, String status,
                                    String reason, String keyStorePath) {
        public CertificateRecord withStatus(String updatedStatus, String updatedReason) {
            return new CertificateRecord(serviceName, serialNumber, generation, issuedAt,
                    expiresAt, updatedStatus, updatedReason, keyStorePath);
        }
    }

    public final class SimulationTlsClient implements AutoCloseable {
        private final SSLContext sslContext;
        private final String serialNumber;
        private final Path simulationDirectory;

        private SimulationTlsClient(SSLContext sslContext, String serialNumber, Path simulationDirectory) {
            this.sslContext = sslContext;
            this.serialNumber = serialNumber;
            this.simulationDirectory = simulationDirectory;
        }

        public SSLContext sslContext() {
            return sslContext;
        }

        @Override
        public void close() throws IOException {
            if (serialNumber != null) {
                certificates.remove(serialNumber);
            }
            deleteSimulationDirectory(simulationDirectory);
        }
    }

    public static final class CertificateConflictException extends RuntimeException {
        public CertificateConflictException(String message) {
            super(message);
        }
    }

    public static final class CertificateNotFoundException extends RuntimeException {
        public CertificateNotFoundException(String message) {
            super(message);
        }
    }

    private static final class RegistryTrustManager extends X509ExtendedTrustManager {
        private final X509ExtendedTrustManager delegate;
        private final ServiceCertificateManager certificateManager;

        private RegistryTrustManager(X509ExtendedTrustManager delegate,
                                     ServiceCertificateManager certificateManager) {
            this.delegate = delegate;
            this.certificateManager = certificateManager;
        }

        private void validate(X509Certificate[] chain) throws CertificateException {
            if (chain == null || chain.length == 0) {
                throw new CertificateException("A client certificate is required");
            }
            certificateManager.validateClientCertificate(chain[0]);
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            delegate.checkClientTrusted(chain, authType);
            validate(chain);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            delegate.checkServerTrusted(chain, authType);
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return delegate.getAcceptedIssuers();
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket)
                throws CertificateException {
            delegate.checkClientTrusted(chain, authType, socket);
            validate(chain);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket)
                throws CertificateException {
            delegate.checkServerTrusted(chain, authType, socket);
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType,
                                       javax.net.ssl.SSLEngine engine) throws CertificateException {
            delegate.checkClientTrusted(chain, authType, engine);
            validate(chain);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType,
                                       javax.net.ssl.SSLEngine engine) throws CertificateException {
            delegate.checkServerTrusted(chain, authType, engine);
        }
    }
}
