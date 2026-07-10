package com.briefly.indexing;

import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.StringJoiner;

/**
 * 청크는 JDBC로 다룬다 — {@code vector} 타입을 Hibernate가 모르고, 어차피 벡터 검색은
 * 네이티브 SQL이라 {@code @Filter}가 닿지 않는다.
 *
 * <p><strong>따라서 모든 쿼리에 {@code team_id} 조건을 직접 쓴다. 이게 진짜 1차 방어선이다.</strong>
 */
@Repository
public class DocumentChunkRepository {

    private final JdbcTemplate jdbc;

    public DocumentChunkRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void deleteByDocument(long documentId, long teamId) {
        jdbc.update("DELETE FROM document_chunks WHERE document_id = ? AND team_id = ?", documentId, teamId);
    }

    public void saveAll(long documentId, long teamId, List<String> contents, List<float[]> embeddings) {
        jdbc.batchUpdate("""
                INSERT INTO document_chunks (document_id, team_id, chunk_index, content, embedding)
                VALUES (?, ?, ?, ?, ?::vector)
                """, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                ps.setLong(1, documentId);
                ps.setLong(2, teamId);
                ps.setInt(3, i);
                ps.setString(4, contents.get(i));
                ps.setString(5, toVectorLiteral(embeddings.get(i)));
            }

            @Override
            public int getBatchSize() {
                return contents.size();
            }
        });
    }

    public int countByDocument(long documentId, long teamId) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM document_chunks WHERE document_id = ? AND team_id = ?",
                Integer.class, documentId, teamId);
        return count == null ? 0 : count;
    }

    /**
     * 테넌트 선필터 + 코사인 유사도 정렬.
     *
     * <p>HNSW는 후필터라 {@code team_id} 조건이 인덱스 스캔 <em>이후</em>에 적용된다.
     * 그대로 두면 {@code LIMIT}보다 적게 돌아온다 — {@code hnsw.iterative_scan}으로
     * 충분한 결과가 모일 때까지 인덱스를 더 스캔하게 한다. {@code SET LOCAL}이므로
     * 트랜잭션이 열려 있어야 하고, 커밋과 함께 사라진다(커넥션 풀 오염 없음).
     */
    @Transactional(readOnly = true)
    public List<Match> search(long teamId, float[] queryEmbedding, int limit) {
        jdbc.execute("SET LOCAL hnsw.iterative_scan = strict_order");

        String vector = toVectorLiteral(queryEmbedding);
        return jdbc.query("""
                SELECT id, document_id, chunk_index, content, 1 - (embedding <=> ?::vector) AS similarity
                FROM document_chunks
                WHERE team_id = ?
                ORDER BY embedding <=> ?::vector
                LIMIT ?
                """,
                (rs, row) -> new Match(
                        rs.getLong("id"),
                        rs.getLong("document_id"),
                        rs.getInt("chunk_index"),
                        rs.getString("content"),
                        rs.getDouble("similarity")),
                vector, teamId, vector, limit);
    }

    private static String toVectorLiteral(float[] embedding) {
        StringJoiner joiner = new StringJoiner(",", "[", "]");
        for (float value : embedding) {
            joiner.add(Float.toString(value));
        }
        return joiner.toString();
    }

    public record Match(long chunkId, long documentId, int chunkIndex, String content, double similarity) {
    }
}
