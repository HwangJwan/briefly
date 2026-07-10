package com.briefly.indexing;

import com.briefly.document.Document;
import com.briefly.document.DocumentRepository;
import com.briefly.document.DocumentStatus;
import com.briefly.storage.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/**
 * 파싱 → 청킹 → 임베딩 → 저장.
 *
 * <p>이 클래스에 {@code @Async}는 없다. 비동기 전환은 {@link DocumentIndexingListener}가 맡는다 —
 * 그래야 테스트가 이 메서드를 직접 불러 동기적으로 검증할 수 있다.
 *
 * <p>트랜잭션을 셋으로 쪼갠다. 하나로 묶으면 (1) {@code INDEXING} 상태가 커밋되지 않아
 * 아무도 진행 중임을 볼 수 없고, (2) 파싱·임베딩이 도는 내내 DB 커넥션을 붙들게 된다.
 * {@code TransactionTemplate}을 쓰는 이유는 같은 빈 안에서 {@code @Transactional} 메서드를
 * 직접 호출하면 프록시를 타지 않기 때문이다.
 */
@Service
public class DocumentIndexer {

    private static final Logger log = LoggerFactory.getLogger(DocumentIndexer.class);

    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository chunkRepository;
    private final StorageService storageService;
    private final TextExtractor textExtractor;
    private final TextChunker textChunker;
    private final EmbeddingModel embeddingModel;
    private final TransactionTemplate transaction;

    public DocumentIndexer(DocumentRepository documentRepository, DocumentChunkRepository chunkRepository,
                           StorageService storageService, TextExtractor textExtractor,
                           TextChunker textChunker, EmbeddingModel embeddingModel,
                           PlatformTransactionManager transactionManager) {
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.storageService = storageService;
        this.textExtractor = textExtractor;
        this.textChunker = textChunker;
        this.embeddingModel = embeddingModel;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * 문서 조회는 {@code @Filter}가 걸린 JPA 경로다. 따라서 이 메서드를 부르는 스레드에
     * <strong>SecurityContext가 있어야 한다.</strong> 비동기 실행 시 전파는 {@code AsyncConfig}가 맡는다.
     */
    public void index(long documentId) {
        Target target = transaction.execute(status -> claim(documentId));
        if (target == null) {
            return;
        }

        try {
            String text = textExtractor.extract(storageService.read(target.storageKey()));
            List<String> chunks = textChunker.chunk(text);
            if (chunks.isEmpty()) {
                log.warn("Document {} produced no text", documentId);
                markFailed(documentId);
                return;
            }

            List<float[]> embeddings = embeddingModel.embed(chunks);

            transaction.executeWithoutResult(status -> {
                // 재인덱싱을 멱등하게 만든다.
                chunkRepository.deleteByDocument(documentId, target.teamId());
                chunkRepository.saveAll(documentId, target.teamId(), chunks, embeddings);
                require(documentId).markIndexed();
            });
            log.info("Indexed document {} into {} chunks", documentId, chunks.size());
        } catch (RuntimeException e) {
            log.error("Failed to index document {}", documentId, e);
            markFailed(documentId);
        }
    }

    /** UPLOADED 인 문서만 집어 INDEXING 으로 표시하고 커밋한다. 재진입 방지도 겸한다. */
    private Target claim(long documentId) {
        Document document = require(documentId);
        if (document.getStatus() != DocumentStatus.UPLOADED) {
            log.debug("Document {} is {}, skipping indexing", documentId, document.getStatus());
            return null;
        }
        document.markIndexing();
        return new Target(document.getTeam().getId(), document.getStorageKey());
    }

    private void markFailed(long documentId) {
        transaction.executeWithoutResult(status -> require(documentId).markFailed());
    }

    private Document require(long documentId) {
        return documentRepository.findById(documentId).orElseThrow(
                () -> new IllegalStateException("Document " + documentId + " not visible to current tenant"));
    }

    private record Target(long teamId, String storageKey) {
    }
}
