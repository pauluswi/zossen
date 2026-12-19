package com.pswied.zossen.serviceidentity;

import java.time.Instant;

public final class ServiceIdentityDtos {

    private ServiceIdentityDtos() {
    }

    public record IssueCertificateRequest(Integer validityDays) {
    }

    public record RevokeCertificateRequest(String reason) {
    }

    public record CertificateResponse(String serviceName, String serialNumber, int generation,
                                      Instant issuedAt, Instant expiresAt, String status, String reason) {
        public static CertificateResponse from(ServiceCertificateManager.CertificateRecord record) {
            return new CertificateResponse(record.serviceName(), record.serialNumber(), record.generation(),
                    record.issuedAt(), record.expiresAt(), record.status(), record.reason());
        }
    }

    public record CertificateAuthorityResponse(String subject, String certificatePem) {
    }
}
