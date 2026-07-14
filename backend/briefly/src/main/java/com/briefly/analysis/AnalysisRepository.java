package com.briefly.analysis;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AnalysisRepository extends JpaRepository<Analysis, Long> {

    /** 항상 team_id와 함께 조회한다. findById는 테넌트 경계를 넘는다. */
    Optional<Analysis> findByIdAndTeamId(Long id, Long teamId);

    List<Analysis> findAllByDocumentIdAndTeamIdOrderByIdDesc(Long documentId, Long teamId);
}
