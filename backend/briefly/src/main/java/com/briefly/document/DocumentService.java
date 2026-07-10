package com.briefly.document;

import com.briefly.storage.StorageProperties;
import com.briefly.storage.StorageService;
import com.briefly.team.TeamRepository;
import com.briefly.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);

    private final DocumentRepository documentRepository;
    private final TeamRepository teamRepository;
    private final UserRepository userRepository;
    private final StorageService storageService;
    private final StorageProperties storageProperties;
    private final ApplicationEventPublisher events;

    public DocumentService(DocumentRepository documentRepository, TeamRepository teamRepository,
                           UserRepository userRepository, StorageService storageService,
                           StorageProperties storageProperties, ApplicationEventPublisher events) {
        this.documentRepository = documentRepository;
        this.teamRepository = teamRepository;
        this.userRepository = userRepository;
        this.storageService = storageService;
        this.storageProperties = storageProperties;
        this.events = events;
    }

    @Transactional
    public Upload createUpload(long teamId, long uploaderId, String filename, String contentType, long sizeBytes) {
        if (sizeBytes > maxFileSize()) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE,
                    "File exceeds " + storageProperties.maxFileSize());
        }

        // 파일명은 키에 넣지 않는다 — 경로 탈출·인코딩 문제를 만들 이유가 없다.
        String storageKey = "teams/%d/%s".formatted(teamId, UUID.randomUUID());

        Document document = documentRepository.save(new Document(
                teamRepository.getReferenceById(teamId),
                userRepository.getReferenceById(uploaderId),
                filename, storageKey, contentType, sizeBytes));

        return new Upload(document, storageService.presignUpload(storageKey, contentType));
    }

    /**
     * 스토리지를 직접 확인해 상태를 확정한다. presigned PUT은 크기를 강제하지 못하므로
     * 여기가 <strong>유일한 실제 검증 지점</strong>이다.
     *
     * <p>실패해도 예외를 던지지 않는다 — 던지면 트랜잭션이 롤백되어 {@code FAILED} 기록이 사라진다.
     * 상태를 커밋한 뒤 컨트롤러가 HTTP 코드를 정한다.
     */
    @Transactional
    public Document complete(long teamId, long documentId) {
        Document document = requireDocument(teamId, documentId);
        if (document.getStatus() != DocumentStatus.PENDING) {
            return document;
        }

        Optional<StorageService.StoredObject> stored = storageService.head(document.getStorageKey());
        if (stored.isEmpty()) {
            log.warn("No object at {} for document {}", document.getStorageKey(), documentId);
            document.markFailed();
            return document;
        }

        long actualSize = stored.get().sizeBytes();
        if (actualSize > maxFileSize()) {
            log.warn("Document {} declared {} bytes but uploaded {} bytes; deleting",
                    documentId, document.getSizeBytes(), actualSize);
            storageService.delete(document.getStorageKey());
            document.markFailed();
            return document;
        }

        document.markUploaded(actualSize);
        // 리스너는 AFTER_COMMIT 에 돌므로, 이 트랜잭션이 롤백되면 인덱싱도 시작되지 않는다.
        events.publishEvent(new DocumentUploadedEvent(documentId));
        return document;
    }

    @Transactional(readOnly = true)
    public List<Document> list(long teamId) {
        return documentRepository.findAllByTeamIdOrderByIdDesc(teamId);
    }

    @Transactional(readOnly = true)
    public Document get(long teamId, long documentId) {
        return requireDocument(teamId, documentId);
    }

    /** 남의 팀 문서는 "권한 없음"이 아니라 "없음"이다 — 존재 자체를 알려주지 않는다. */
    private Document requireDocument(long teamId, long documentId) {
        return documentRepository.findByIdAndTeamId(documentId, teamId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));
    }

    private long maxFileSize() {
        return storageProperties.maxFileSize().toBytes();
    }

    public record Upload(Document document, String uploadUrl) {
    }
}
