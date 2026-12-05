package com.truthtrack.research;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class EvidencePersistenceRepository {

    private final JdbcTemplate jdbcTemplate;

    public EvidencePersistenceRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public long saveClaim(long investigationId, String claimText, String claimType) {
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO claims (investigation_id, claim_text, claim_type)
                VALUES (?, ?, ?)
                RETURNING id
                """,
                Long.class,
                investigationId,
                claimText,
                claimType
        );
        return requireId(id, "claims");
    }

    public long saveResearchQuery(
            long investigationId,
            String provider,
            String queryText,
            String status,
            int resultCount) {
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO research_queries (investigation_id, provider, query_text, status, result_count)
                VALUES (?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                investigationId,
                provider,
                queryText,
                status,
                resultCount
        );
        return requireId(id, "research_queries");
    }

    public long upsertSource(RetrievedSource source) {
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO sources (url, canonical_url, title, publisher, source_type)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (canonical_url) WHERE canonical_url IS NOT NULL
                DO UPDATE SET title = EXCLUDED.title, publisher = EXCLUDED.publisher
                RETURNING id
                """,
                Long.class,
                source.url(),
                source.canonicalUrl(),
                source.title(),
                source.publisher(),
                source.sourceType()
        );
        return requireId(id, "sources");
    }

    public long upsertSourceVersion(long sourceId, String contentHash, String extractionMethod) {
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO source_versions (source_id, content_hash, extraction_method)
                VALUES (?, ?, ?)
                ON CONFLICT (source_id, content_hash)
                DO UPDATE SET retrieved_at = CURRENT_TIMESTAMP
                RETURNING id
                """,
                Long.class,
                sourceId,
                contentHash,
                extractionMethod
        );
        return requireId(id, "source_versions");
    }

    public long savePassage(long sourceVersionId, int passageIndex, String passageText) {
        return savePassage(sourceVersionId, null, passageIndex, passageText);
    }

    public long savePassage(
            long sourceVersionId,
            Integer pageNumber,
            int passageIndex,
            String passageText) {
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO source_passages (source_version_id, page_number, passage_index, passage_text)
                VALUES (?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                sourceVersionId,
                pageNumber,
                passageIndex,
                passageText
        );
        return requireId(id, "source_passages");
    }

    public long saveEvidenceItem(
            long claimId,
            long passageId,
            String stance,
            Double relevance,
            String reasoning) {
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO evidence_items (claim_id, passage_id, stance, relevance, reasoning)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (claim_id, passage_id)
                DO UPDATE SET stance = EXCLUDED.stance,
                              relevance = EXCLUDED.relevance,
                              reasoning = EXCLUDED.reasoning
                RETURNING id
                """,
                Long.class,
                claimId,
                passageId,
                stance,
                relevance,
                reasoning
        );
        return requireId(id, "evidence_items");
    }

    public void saveContradiction(
            long claimId,
            long evidenceAId,
            long evidenceBId,
            String explanation) {
        if (evidenceAId == evidenceBId) {
            return;
        }
        jdbcTemplate.update(
                """
                INSERT INTO contradictions (claim_id, evidence_a_id, evidence_b_id, explanation)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (claim_id, evidence_a_id, evidence_b_id)
                DO UPDATE SET explanation = EXCLUDED.explanation
                """,
                claimId,
                evidenceAId,
                evidenceBId,
                explanation
        );
    }

    public long saveAnalysis(
            long investigationId,
            String model,
            String promptVersion,
            String verdict,
            String resultJson) {
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO analyses (investigation_id, model, prompt_version, verdict, result_json)
                VALUES (?, ?, ?, ?, CAST(? AS jsonb))
                RETURNING id
                """,
                Long.class,
                investigationId,
                model,
                promptVersion,
                verdict,
                resultJson
        );
        return requireId(id, "analyses");
    }

    public Optional<SavedAnalysis> findLatestAnalysis(long investigationId) {
        List<SavedAnalysis> rows = jdbcTemplate.query(
                """
                SELECT id, model, prompt_version, verdict, result_json::text AS result_json, created_at
                FROM analyses
                WHERE investigation_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT 1
                """,
                (rs, rowNum) -> new SavedAnalysis(
                        rs.getLong("id"),
                        rs.getString("model"),
                        rs.getString("prompt_version"),
                        rs.getString("verdict"),
                        rs.getString("result_json"),
                        rs.getObject("created_at", OffsetDateTime.class)
                ),
                investigationId
        );
        return rows.stream().findFirst();
    }

    private long requireId(Long id, String tableName) {
        if (id == null) {
            throw new IllegalStateException("Failed to obtain generated ID from " + tableName);
        }
        return id;
    }

    public record SavedAnalysis(
            long id,
            String model,
            String promptVersion,
            String verdict,
            String resultJson,
            OffsetDateTime createdAt
    ) {
    }
}
