package com.briefly.analysis;

import com.briefly.document.Document;
import com.briefly.team.Team;
import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 회의록 분석 결과. {@code @FilterDef}는 {@link Document}에 한 번만 선언돼 있고
 * (애플리케이션 전역), 여기서는 같은 이름으로 {@code @Filter}만 참조한다. 새 테넌트
 * 엔티티엔 이 한 줄을 반드시 붙여 JPA 경로의 team_id 누락 실수를 막는다.
 */
@Filter(name = Document.TEAM_FILTER, condition = "team_id = :teamId")
@Entity
@Table(name = "analyses")
public class Analysis {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_id", nullable = false)
    private Document document;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "team_id", nullable = false)
    private Team team;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AnalysisType type;

    /**
     * 모델 원본 결과(요약 + 액션아이템)를 직렬화한 JSON. 서비스에서 Jackson 3으로 직렬화해
     * 넣으므로 Hibernate의 JSON 바인딩(FormatMapper)에 의존하지 않는다 — String을 jsonb로
     * 그대로 저장한다.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private String result;

    @OneToMany(mappedBy = "analysis", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ActionItem> actionItems = new ArrayList<>();

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    protected Analysis() {
    }

    public Analysis(Document document, Team team, AnalysisType type, String result) {
        this.document = document;
        this.team = team;
        this.type = type;
        this.result = result;
    }

    /** 액션아이템은 분석을 통해서만 생성된다. team은 분석과 동일하다. */
    public ActionItem addActionItem(String content, String assignee) {
        ActionItem item = new ActionItem(this, team, content, assignee);
        actionItems.add(item);
        return item;
    }

    public Long getId() {
        return id;
    }

    public Document getDocument() {
        return document;
    }

    public Team getTeam() {
        return team;
    }

    public AnalysisType getType() {
        return type;
    }

    public String getResult() {
        return result;
    }

    public List<ActionItem> getActionItems() {
        return actionItems;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
