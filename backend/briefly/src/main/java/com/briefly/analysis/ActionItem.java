package com.briefly.analysis;

import com.briefly.document.Document;
import com.briefly.team.Team;
import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;

import java.time.LocalDateTime;

/** 분석에서 추출한 할 일. 협업(담당자·상태 관리)은 후순위지만 추출·저장은 지금 한다. */
@Filter(name = Document.TEAM_FILTER, condition = "team_id = :teamId")
@Entity
@Table(name = "action_items")
public class ActionItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "analysis_id", nullable = false)
    private Analysis analysis;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "team_id", nullable = false)
    private Team team;

    @Column(nullable = false, columnDefinition = "text")
    private String content;

    @Column(length = 255)
    private String assignee;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ActionItemStatus status;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    protected ActionItem() {
    }

    ActionItem(Analysis analysis, Team team, String content, String assignee) {
        this.analysis = analysis;
        this.team = team;
        this.content = content;
        this.assignee = assignee;
        this.status = ActionItemStatus.OPEN;
    }

    public Long getId() {
        return id;
    }

    public String getContent() {
        return content;
    }

    public String getAssignee() {
        return assignee;
    }

    public ActionItemStatus getStatus() {
        return status;
    }
}
