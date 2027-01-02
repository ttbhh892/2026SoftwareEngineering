package com.campus.animal.animal.infrastructure;

import com.campus.animal.animal.application.ClueHistoryEntry;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ClueMapper {
    String COLUMNS = "id,reporter_id,area_id,animal_id,appearance,found_at,status,version,reviewer_id,recommendation,target_animal_id,note,created_at,updated_at,media_ids";
    String FILTER = """
        <where>
        <choose>
          <when test="view == 'MINE'">reporter_id=#{actorId}</when>
          <when test="view == 'VERIFICATION'">status IN ('PENDING_VERIFICATION','VERIFYING')
            <if test="!admin">AND (reviewer_id IS NULL OR reviewer_id=#{actorId})</if>
          </when>
          <otherwise>status='PENDING_APPROVAL'</otherwise>
        </choose>
        <if test="status != null">AND status=#{status}</if>
        </where>
        """;
    @Select("SELECT " + COLUMNS + " FROM animal_clues WHERE id=#{id}")
    ClueRow find(long id);
    @Select("SELECT " + COLUMNS + " FROM animal_clues WHERE id=#{id} FOR UPDATE")
    ClueRow lock(long id);
    @Insert("""
        INSERT INTO animal_clues(id,reporter_id,area_id,animal_id,appearance,found_at,status,version,
            reviewer_id,recommendation,target_animal_id,note,created_at,updated_at,media_ids)
        VALUES(#{id},#{reporterId},#{areaId},#{animalId},#{appearance},#{foundAt},#{status},#{version},
            #{reviewerId},#{recommendation},#{targetAnimalId},#{note},#{createdAt},#{updatedAt},#{mediaIds})
        """)
    void insert(ClueRow row);
    @Update("""
        UPDATE animal_clues SET animal_id=#{row.animalId},status=#{row.status},version=#{row.version},
            reviewer_id=#{row.reviewerId},recommendation=#{row.recommendation},
            target_animal_id=#{row.targetAnimalId},note=#{row.note},updated_at=#{row.updatedAt}
        WHERE id=#{row.id} AND version=#{expected}
        """)
    int update(@Param("row") ClueRow row, @Param("expected") int expected);
    @Select("<script>SELECT " + COLUMNS + " FROM animal_clues " + FILTER
        + " ORDER BY created_at <choose><when test='ascending'>ASC</when><otherwise>DESC</otherwise></choose>,"
        + " id <choose><when test='ascending'>ASC</when><otherwise>DESC</otherwise></choose>"
        + " LIMIT #{size} OFFSET #{offset}</script>")
    List<ClueRow> list(@Param("actorId") long actorId, @Param("admin") boolean admin,
            @Param("view") String view, @Param("status") String status,
            @Param("ascending") boolean ascending, @Param("size") int size, @Param("offset") long offset);
    @Select("<script>SELECT COUNT(*) FROM animal_clues " + FILTER + "</script>")
    long count(@Param("actorId") long actorId, @Param("admin") boolean admin,
            @Param("view") String view, @Param("status") String status);
    @Select("""
        SELECT version,action,status,reason,createdAt FROM (
            SELECT 0 AS version,'SUBMIT' AS action,'PENDING_VERIFICATION' AS status,
                NULL AS reason,created_at AS createdAt FROM animal_clues WHERE id=#{id}
            UNION ALL
            SELECT resulting_version AS version,action,to_status AS status,reason,created_at AS createdAt
                FROM animal_clue_decisions WHERE clue_id=#{id}
        ) AS entries ORDER BY version LIMIT #{size} OFFSET #{offset}
        """)
    List<ClueHistoryEntry> history(@Param("id") long id, @Param("size") int size, @Param("offset") long offset);

    @Select("SELECT 1 + COUNT(*) FROM animal_clue_decisions WHERE clue_id=#{id}")
    long historyCount(long id);

    @Insert("""
        INSERT INTO animal_clue_decisions(id,clue_id,operator_id,action,from_status,to_status,
            target_animal_id,reason,resulting_version,request_id,created_at)
        VALUES(#{id},#{clueId},#{operatorId},#{action},#{fromStatus},#{toStatus},
            #{targetId},#{reason},#{version},#{requestId},#{at})
        """)
    void appendDecision(long id, long clueId, long operatorId, String action, String fromStatus,
            String toStatus, Long targetId, String reason, int version, String requestId, Instant at);
}
