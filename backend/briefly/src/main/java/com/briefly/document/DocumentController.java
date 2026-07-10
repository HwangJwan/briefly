package com.briefly.document;

import com.briefly.storage.StorageProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/documents")
public class DocumentController {

    private final DocumentService documentService;
    private final StorageProperties storageProperties;

    public DocumentController(DocumentService documentService, StorageProperties storageProperties) {
        this.documentService = documentService;
        this.storageProperties = storageProperties;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MEMBER')")
    public UploadResponse createUpload(@AuthenticationPrincipal Jwt jwt,
                                       @Valid @RequestBody UploadRequest request) {
        DocumentService.Upload upload = documentService.createUpload(
                teamId(jwt), userId(jwt), request.filename(), request.contentType(), request.sizeBytes());

        return new UploadResponse(
                upload.document().getId(),
                upload.uploadUrl(),
                storageProperties.presignTtl().toSeconds());
    }

    /**
     * 업로드가 실제로 이뤄졌는지 스토리지에 확인한다.
     * 확인에 실패하면 문서는 {@code FAILED}로 커밋되고 422가 나간다.
     */
    @PostMapping("/{id}/complete")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MEMBER')")
    public ResponseEntity<DocumentResponse> complete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        Document document = documentService.complete(teamId(jwt), id);
        HttpStatus status = document.getStatus() == DocumentStatus.FAILED
                ? HttpStatus.UNPROCESSABLE_CONTENT
                : HttpStatus.OK;
        return ResponseEntity.status(status).body(DocumentResponse.from(document));
    }

    @GetMapping
    public List<DocumentResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return documentService.list(teamId(jwt)).stream().map(DocumentResponse::from).toList();
    }

    @GetMapping("/{id}")
    public DocumentResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return DocumentResponse.from(documentService.get(teamId(jwt), id));
    }

    private static long teamId(Jwt jwt) {
        Number teamId = jwt.getClaim("teamId");
        return teamId.longValue();
    }

    private static long userId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }

    record UploadRequest(
            @NotBlank @Size(max = 255) String filename,
            @NotBlank @Size(max = 128) String contentType,
            @Positive long sizeBytes
    ) {
    }

    record UploadResponse(long documentId, String uploadUrl, long expiresIn) {
    }

    record DocumentResponse(long id, String filename, String contentType, long sizeBytes,
                            String status, LocalDateTime createdAt) {

        static DocumentResponse from(Document document) {
            return new DocumentResponse(
                    document.getId(), document.getFilename(), document.getContentType(),
                    document.getSizeBytes(), document.getStatus().name(), document.getCreatedAt());
        }
    }
}
