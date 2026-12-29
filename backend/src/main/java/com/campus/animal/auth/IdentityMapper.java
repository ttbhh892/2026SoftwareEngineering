package com.campus.animal.auth;

import java.util.Set;
import org.apache.ibatis.annotations.*;

@Mapper
interface IdentityMapper {
    record Account(long id, String passwordHash, String status) {}

    @Select("SELECT id, password_hash, status FROM users WHERE username=#{name} FOR UPDATE")
    Account find(String name);

    @Insert("""
            INSERT INTO users(id,username,password_hash,nickname,status)
            VALUES(#{id},#{username},#{hash},#{nickname},'ACTIVE')
            """)
    void register(long id, String username, String hash, String nickname);

    @Insert("INSERT INTO user_roles(user_id,role_id) SELECT #{id},id FROM roles WHERE code=#{role}")
    int grant(long id, String role);

    @Select("""
            SELECT r.code FROM roles r JOIN user_roles ur ON r.id=ur.role_id
            JOIN users u ON u.id=ur.user_id JOIN auth_sessions s ON s.user_id=u.id
            WHERE u.id=#{id} AND u.status='ACTIVE' AND s.session_id=#{sid}
            AND s.expires_at>CURRENT_TIMESTAMP
            """)
    Set<String> roles(long id, String sid);
}
