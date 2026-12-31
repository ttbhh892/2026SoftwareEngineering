package com.campus.animal.support.media;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
class OrphanMediaCleanup {
    private static final Logger LOG = LoggerFactory.getLogger(OrphanMediaCleanup.class);
    private final JdbcTemplate db;
    private final MediaObjectStore objects;

    OrphanMediaCleanup(JdbcTemplate db, MediaObjectStore objects) {
        this.db = db;
        this.objects = objects;
    }

    @Scheduled(initialDelayString = "PT1H", fixedDelayString = "PT1H")
    void clean() {
        var cutoff = Timestamp.from(Instant.now().minus(24, ChronoUnit.HOURS));
        var candidates = db.query("""
                SELECT f.id, f.object_key, f.status FROM media_files f
                WHERE (f.status = 'READY' AND f.created_at < ?
                       AND NOT EXISTS (SELECT 1 FROM media_bindings b WHERE b.media_id = f.id))
                   OR f.status = 'DELETING'
                ORDER BY f.created_at LIMIT 100
                """, (rs, n) -> new Candidate(rs.getLong("id"), rs.getString("object_key"),
                        rs.getString("status")), cutoff);
        for (var candidate : candidates) {
            try {
                if (candidate.status().equals("READY")) {
                    int marked = db.update("""
                            UPDATE media_files f SET f.status = 'DELETING'
                            WHERE f.id = ? AND f.status = 'READY' AND f.created_at < ?
                              AND NOT EXISTS (SELECT 1 FROM media_bindings b WHERE b.media_id = f.id)
                            """, candidate.id(), cutoff);
                    if (marked == 0) continue;
                }
                objects.remove(candidate.key());
                db.update("DELETE FROM media_files WHERE id = ? AND status = 'DELETING'", candidate.id());
            } catch (RuntimeException ex) {
                LOG.warn("Orphan media cleanup will retry media id {}", candidate.id(), ex);
            }
        }
    }

    private record Candidate(long id, String key, String status) {}
}
