package com.briefly.document;

/** 업로드가 스토리지에서 확인되어 {@code UPLOADED} 로 확정된 시점. */
public record DocumentUploadedEvent(long documentId) {
}
