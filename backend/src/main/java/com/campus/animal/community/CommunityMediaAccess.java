package com.campus.animal.community;

import com.campus.animal.community.api.CommunityMediaAccessPort;
import com.campus.animal.support.api.CurrentUser;
import com.campus.animal.support.api.MediaVisibilityPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
class CommunityMediaAccess implements CommunityMediaAccessPort, MediaVisibilityPort {
    private final JdbcTemplate db;
    CommunityMediaAccess(JdbcTemplate db) { this.db = db; }
    /** Existing support SPI: its caller already resolves an actual binding for the media ID.
     * Only community rows are queried here; the media module never imports community internals. */
    @Override public boolean canReadPublic(String targetType, long postId) {
        if (!"COMMUNITY_POST".equals(targetType) || postId <= 0) return false;
        return db.queryForObject("SELECT COUNT(*) FROM community_posts WHERE id=? AND visibility='PUBLIC' AND status='VISIBLE' AND JSON_LENGTH(media_ids)>0",
                Integer.class, postId) == 1;
    }
    @Override public boolean canRead(CurrentUser actorOrGuest, long postId, long mediaId) {
        if (postId <= 0 || mediaId <= 0) return false;
        return db.queryForObject("""
            SELECT COUNT(*) FROM community_posts WHERE id=? AND visibility='PUBLIC' AND status='VISIBLE'
            AND JSON_CONTAINS(media_ids,CAST(? AS JSON))
            """, Integer.class, postId, Long.toString(mediaId)) == 1;
    }
}
