package com.briefly.indexing;

import com.briefly.document.DocumentUploadedEvent;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class DocumentIndexingListener {

    private final DocumentIndexer indexer;

    public DocumentIndexingListener(DocumentIndexer indexer) {
        this.indexer = indexer;
    }

    /**
     * <strong>AFTER_COMMIT 이어야 한다.</strong> 커밋 전에 돌면 워커 스레드의 트랜잭션에서는
     * 아직 {@code UPLOADED} 가 보이지 않는다.
     *
     * <p>{@code @Async} 로 요청 스레드를 즉시 놓아준다. 20MB PDF 파싱은 수십 초가 걸릴 수 있고,
     * 그동안 HTTP 요청을 붙들고 있을 이유가 없다.
     */
    @Async("indexingExecutor")
    @TransactionalEventListener
    public void onDocumentUploaded(DocumentUploadedEvent event) {
        indexer.index(event.documentId());
    }
}
