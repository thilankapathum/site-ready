package dev.thilanka.site_ready.controller;

import dev.thilanka.site_ready.dto.ExchangeFileResponse;
import dev.thilanka.site_ready.entity.ExchangeFile;
import dev.thilanka.site_ready.entity.User;
import dev.thilanka.site_ready.service.FileExchangeService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/**
 * File Exchange — vendor → operator file sharing, separate from the SSV document pipeline.
 * Uploads are a raw streamed PUT body (not multipart) so the global 50 MB multipart limit used by
 * SSV uploads is untouched and multi-GB files never get buffered to memory or a temp file.
 */
@RestController
@RequestMapping("/file-exchange")
@RequiredArgsConstructor
public class FileExchangeController {

    private final FileExchangeService service;

    @GetMapping
    public ResponseEntity<ExchangeFileResponse.ListResponse> list(
            @RequestParam(required = false) UUID companyId,
            @AuthenticationPrincipal User user
    ) {
        return ResponseEntity.ok(service.list(user, companyId));
    }

    @PutMapping
    public ResponseEntity<ExchangeFileResponse> upload(
            @RequestParam String name,
            @RequestParam(required = false) String note,
            @AuthenticationPrincipal User user,
            HttpServletRequest request
    ) throws IOException {
        long size = request.getContentLengthLong();
        if (size < 0) throw new IllegalArgumentException("Content-Length header is required");
        return ResponseEntity.ok(service.upload(user, name, size, note, request.getInputStream()));
    }

    @PostMapping("/{id}/download-token")
    public ResponseEntity<Map<String, String>> downloadToken(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
    ) {
        return ResponseEntity.ok(Map.of("token", service.createDownloadToken(id, user)));
    }

    /** Public route (permitAll) — authorised by the single-use token from /download-token. */
    @GetMapping("/{id}/download")
    public ResponseEntity<InputStreamResource> download(@PathVariable UUID id, @RequestParam String token) {
        ExchangeFile f = service.redeemDownloadToken(id, token);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(f.getFileName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.APPLICATION_OCTET_STREAM) // never render vendor content inline
                .contentLength(f.getSizeBytes())
                .body(new InputStreamResource(service.openStream(f)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id, @AuthenticationPrincipal User user) {
        service.delete(id, user);
        return ResponseEntity.noContent().build();
    }
}
