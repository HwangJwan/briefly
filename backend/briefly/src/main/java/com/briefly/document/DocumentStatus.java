package com.briefly.document;

public enum DocumentStatus {
    /** presigned URL 발급됨. 아직 스토리지에 파일이 있는지 모른다. */
    PENDING,
    /** 스토리지에서 실제 존재·크기를 확인함. 인덱싱 대기. */
    UPLOADED,
    /** 파싱·청킹·임베딩 진행 중. */
    INDEXING,
    /** 청크와 임베딩이 저장됨. 검색 가능. */
    INDEXED,
    /** 업로드가 없었거나 크기 제한을 넘겼거나, 인덱싱에 실패했다. */
    FAILED
}
