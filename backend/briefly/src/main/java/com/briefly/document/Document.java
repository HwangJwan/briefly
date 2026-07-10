package com.briefly.document;

import com.briefly.team.Team;
import com.briefly.tenant.CurrentTeamIdResolver;
import com.briefly.user.User;
import jakarta.persistence.*;
import org.hibernate.annotations.*;

import java.time.LocalDateTime;

/**
 * 테넌트 격리 2차 방어선. 1차는 리포지토리의 명시적 {@code team_id} 조건이다.
 *
 * <p>{@code autoEnabled}가 없으면 세션마다 {@code enableFilter}를 불러야 하고, 잊으면
 * 예외도 없이 필터가 없는 채로 돈다. {@code applyToLoadByKey}가 없으면 {@code findById}가
 * 필터를 건너뛴다.
 */
@FilterDef(
        name = Document.TEAM_FILTER,
        autoEnabled = true,
        applyToLoadByKey = true,
        parameters = @ParamDef(name = "teamId", type = Long.class, resolver = CurrentTeamIdResolver.class)
)
@Filter(name = Document.TEAM_FILTER, condition = "team_id = :teamId")
@Entity
@Table(name = "documents")
public class Document {

    public static final String TEAM_FILTER = "teamFilter";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "team_id", nullable = false)
    private Team team;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "uploader_id", nullable = false)
    private User uploader;

    @Column(nullable = false)
    private String filename;

    @Column(name = "storage_key", nullable = false, unique = true, length = 512)
    private String storageKey;

    @Column(name = "content_type", nullable = false, length = 128)
    private String contentType;

    /** 발급 시엔 클라이언트가 선언한 값, 확정 후엔 스토리지에서 읽은 실제 값. */
    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DocumentStatus status;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    protected Document() {
    }

    public Document(Team team, User uploader, String filename, String storageKey,
                    String contentType, long declaredSizeBytes) {
        this.team = team;
        this.uploader = uploader;
        this.filename = filename;
        this.storageKey = storageKey;
        this.contentType = contentType;
        this.sizeBytes = declaredSizeBytes;
        this.status = DocumentStatus.PENDING;
    }

    public void markUploaded(long actualSizeBytes) {
        this.sizeBytes = actualSizeBytes;
        this.status = DocumentStatus.UPLOADED;
    }

    public void markIndexing() {
        this.status = DocumentStatus.INDEXING;
    }

    public void markIndexed() {
        this.status = DocumentStatus.INDEXED;
    }

    public void markFailed() {
        this.status = DocumentStatus.FAILED;
    }

    public Long getId() {
        return id;
    }

    public Team getTeam() {
        return team;
    }

    public User getUploader() {
        return uploader;
    }

    public String getFilename() {
        return filename;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public String getContentType() {
        return contentType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public DocumentStatus getStatus() {
        return status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
