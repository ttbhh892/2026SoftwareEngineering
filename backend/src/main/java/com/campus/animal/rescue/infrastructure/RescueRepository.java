package com.campus.animal.rescue.infrastructure;
import com.campus.animal.rescue.domain.RescueClue;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
@Repository
public class RescueRepository {
    private final JdbcTemplate db;
    public JdbcTemplate jdbc() { return db; }
    public RescueRepository(JdbcTemplate db) { this.db=db; }
    public Optional<RescueClue> find(long id,boolean lock) {
        return db.query("SELECT * FROM rescue_clues WHERE id=?"+(lock?" FOR UPDATE":""),(r,n)->new RescueClue(
            r.getLong("id"),r.getLong("reporter_id"),r.getLong("area_id"),r.getString("summary"),r.getString("private_data"),r.getString("media_ids"),
            r.getString("status"),(Long)r.getObject("verifier_id"),r.getString("reason"),r.getInt("version"),r.getTimestamp("created_at").toInstant()),id).stream().findFirst();
    }
}
