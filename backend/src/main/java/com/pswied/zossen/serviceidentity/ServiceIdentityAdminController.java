package com.pswied.zossen.serviceidentity;

import com.pswied.zossen.serviceidentity.ServiceIdentityDtos.CertificateAuthorityResponse;
import com.pswied.zossen.serviceidentity.ServiceIdentityDtos.CertificateResponse;
import com.pswied.zossen.serviceidentity.ServiceIdentityDtos.IssueCertificateRequest;
import com.pswied.zossen.serviceidentity.ServiceIdentityDtos.RevokeCertificateRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/service-identity/admin")
public class ServiceIdentityAdminController {

    private final ServiceCertificateManager certificateManager;

    public ServiceIdentityAdminController(ServiceCertificateManager certificateManager) {
        this.certificateManager = certificateManager;
    }

    @GetMapping("/certificates")
    public List<CertificateResponse> listCertificates() {
        return certificateManager.listCertificates().stream().map(CertificateResponse::from).toList();
    }

    @GetMapping("/certificates/{serialNumber}")
    public CertificateResponse getCertificate(@PathVariable String serialNumber) {
        return CertificateResponse.from(certificateManager.findCertificate(serialNumber));
    }

    @PostMapping("/certificates/{serviceName}")
    public CertificateResponse issueCertificate(@PathVariable String serviceName,
                                                @RequestBody(required = false) IssueCertificateRequest request)
            throws Exception {
        int validityDays = request == null || request.validityDays() == null ? 365 : request.validityDays();
        return CertificateResponse.from(certificateManager.issueCertificate(serviceName, validityDays));
    }

    @PostMapping("/certificates/{serviceName}/rotate")
    public CertificateResponse rotateCertificate(@PathVariable String serviceName,
                                                 @RequestBody(required = false) IssueCertificateRequest request)
            throws Exception {
        int validityDays = request == null || request.validityDays() == null ? 365 : request.validityDays();
        return CertificateResponse.from(certificateManager.rotateCertificate(serviceName, validityDays));
    }

    @PostMapping("/certificates/{serialNumber}/revoke")
    public CertificateResponse revokeCertificate(@PathVariable String serialNumber,
                                                 @RequestBody RevokeCertificateRequest request)
            throws IOException {
        return CertificateResponse.from(certificateManager.revokeCertificate(
                serialNumber, request == null ? null : request.reason()));
    }

    @GetMapping("/ca")
    public CertificateAuthorityResponse certificateAuthority() throws IOException {
        return new CertificateAuthorityResponse("CN=Zossen Local Mock CA",
                certificateManager.certificateAuthorityPem());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException exception) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("error", "Bad Request", "message", exception.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> internalStateError(IllegalStateException exception) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", "Internal Server Error", "message", exception.getMessage()));
    }

    @ExceptionHandler(ServiceCertificateManager.CertificateConflictException.class)
    public ResponseEntity<Map<String, String>> conflict(
            ServiceCertificateManager.CertificateConflictException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("error", "Conflict", "message", exception.getMessage()));
    }

    @ExceptionHandler(ServiceCertificateManager.CertificateNotFoundException.class)
    public ResponseEntity<Map<String, String>> notFound(
            ServiceCertificateManager.CertificateNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("error", "Not Found", "message", exception.getMessage()));
    }
}
