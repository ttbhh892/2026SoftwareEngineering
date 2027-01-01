package com.campus.animal.community;

import com.campus.animal.community.api.CommunityMediaAccessPort;
import com.campus.animal.support.api.CurrentUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
class CommunityMediaAccess implements CommunityMediaAccessPort {
    private final JdbcTemplate db;
    CommunityMediaAccess(JdbcTemplate db) { this.db = db; }
    @Override public boolean canRead(CurrentUser actorOrGuest, long postId, long mediaId) {
        if (postId <= 0 || mediaId <= 0) return false;
        return db.queryForObject("""
            SELECT COUNT(*) FROM community_posts WHERE id=? AND visibility='PUBLIC' AND status='VISIBLE'
            AND JSON_CONTAINS(media_ids,CAST(? AS JSON))
            """, Integer.class, postId, Long.toString(mediaId)) == 1;
    }
}
