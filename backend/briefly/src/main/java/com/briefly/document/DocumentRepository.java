package com.briefly.document;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DocumentRepository extends JpaRepository<Document, Long> {

    /**
     * 항상 team_id와 함께 조회한다. {@code findById}는 테넌트 경계를 넘으므로 쓰지 않는다
     * (Hibernate @Filter도 기본값으론 PK 조회를 거르지 못한다).
     */
    Optional<Document> findByIdAndTeamId(Long id, Long teamId);

    List<Document> findAllByTeamIdOrderByIdDesc(Long teamId);
}
