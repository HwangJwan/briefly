package com.briefly.document;

public enum DocumentStatus {
    /** presigned URL 발급됨. 아직 스토리지에 파일이 있는지 모른다. */
    PENDING,
    /** 스토리지에서 실제 존재·크기를 확인함. */
    UPLOADED,
    /** 업로드가 없었거나 크기 제한을 넘겼다. 오브젝트는 삭제됨. */
    FAILED
}
