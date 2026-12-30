package com.campus.animal.animal.infrastructure;

import com.campus.animal.animal.api.AreaQuery;
import com.campus.animal.animal.application.PublicAnimal;
import com.campus.animal.animal.domain.*;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface AnimalMapper {
    String COLUMNS = "id,area_id,display_name,species,appearance,status,version,created_at,updated_at";
    String PUBLIC_COLUMNS = "a.id,a.display_name,a.species,a.appearance,r.public_name AS area_name,a.status";
    String PUBLIC_FILTER = "a.status NOT IN ('ARCHIVED','DECEASED')";

    @Select("SELECT " + COLUMNS + " FROM animals WHERE id=#{id}")
    Animal find(long id);
    @Select("SELECT " + COLUMNS + " FROM animals WHERE id=#{id} FOR UPDATE")
    Animal lock(long id);
    @Insert("""
        INSERT INTO animals(id,area_id,display_name,species,appearance,status,version,created_at,updated_at)
        VALUES(#{id},#{areaId},#{displayName},#{species},#{appearance},#{status},#{version},#{createdAt},#{updatedAt})
        """)
    void insert(Animal row);
    @Update("""
        UPDATE animals SET area_id=#{row.areaId},display_name=#{row.displayName},species=#{row.species},
        appearance=#{row.appearance},status=#{row.status},version=#{row.version},updated_at=#{row.updatedAt}
        WHERE id=#{row.id} AND version=#{expected}
        """)
    int update(@Param("row") Animal row, @Param("expected") int expected);

    @Select("<script>SELECT " + PUBLIC_COLUMNS + " FROM animals a JOIN activity_areas r ON r.id=a.area_id WHERE "
        + PUBLIC_FILTER + " <if test='status != null'>AND a.status=#{status}</if>"
        + " ORDER BY a.created_at <choose><when test='ascending'>ASC</when><otherwise>DESC</otherwise></choose>,"
        + " a.id <choose><when test='ascending'>ASC</when><otherwise>DESC</otherwise></choose>"
        + " LIMIT #{size} OFFSET #{offset}</script>")
    List<PublicAnimal> listPublic(@Param("status") AnimalStatus status, @Param("ascending") boolean ascending,
            @Param("size") int size, @Param("offset") long offset);
    @Select("<script>SELECT COUNT(*) FROM animals a JOIN activity_areas r ON r.id=a.area_id WHERE "
        + PUBLIC_FILTER + " <if test='status != null'>AND a.status=#{status}</if></script>")
    long countPublic(@Param("status") AnimalStatus status);
    @Select("SELECT " + PUBLIC_COLUMNS + " FROM animals a JOIN activity_areas r ON r.id=a.area_id WHERE a.id=#{id} AND " + PUBLIC_FILTER)
    PublicAnimal getPublic(long id);
    @Select("SELECT id,public_name FROM activity_areas ORDER BY id")
    List<AreaQuery.Area> listAreas();
    @Select("SELECT id,public_name FROM activity_areas WHERE id=#{id}")
    AreaQuery.Area area(long id);
}
