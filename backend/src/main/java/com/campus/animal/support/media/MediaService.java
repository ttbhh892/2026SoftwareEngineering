package com.campus.animal.support.media;

import com.campus.animal.support.web.BusinessException;
import com.campus.animal.support.api.MediaVisibilityPort;
import java.security.SecureRandom;
import java.util.HexFormat;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
class MediaService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final JdbcTemplate db;
    private final MediaObjectStore objects;
    private final ObjectProvider<MediaVisibilityPort> visibility;

    MediaService(JdbcTemplate db, MediaObjectStore objects, ObjectProvider<MediaVisibilityPort> visibility) {
        this.db = db;
        this.objects = objects;
        this.visibility = visibility;
    }

    MediaUpload upload(long userId, String purpose, MultipartFile file) {
        if (!purpose.equals("ANIMAL_CLUE") && !purpose.equals("COMMUNITY_POST")
                && !purpose.equals("ADOPTION_PRIVATE") && !purpose.equals("RESCUE_CLUE")) {
            throw new BusinessException("INVALID_PURPOSE", "图片用途无效", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        if (file.isEmpty()) throw new BusinessException("INVALID_IMAGE", "图片为空", HttpStatus.UNPROCESSABLE_ENTITY);
        if (file.getSize() > ImageSanitizer.MAX_BYTES) throw ImageSanitizer.tooLarge();
        ImageSanitizer.SanitizedImage image;
        try {
            image = ImageSanitizer.sanitize(file.getBytes());
        } catch (java.io.IOException ex) {
            throw new BusinessException("INVALID_IMAGE", "无法读取图片", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        String extension = image.mimeType().equals("image/jpeg") ? "jpg" : "png";
        String filename = file.getOriginalFilename();
        String suppliedType = file.getContentType();
        boolean validExtension = filename != null && (filename.toLowerCase(java.util.Locale.ROOT).endsWith("." + extension)
                || extension.equals("jpg") && filename.toLowerCase(java.util.Locale.ROOT).endsWith(".jpeg"));
        if (!validExtension || !image.mimeType().equalsIgnoreCase(suppliedType)) {
            throw new BusinessException("INVALID_IMAGE", "文件扩展名或类型与图片内容不符", HttpStatus.UNPROCESSABLE_ENTITY);
        }

        long id = RANDOM.nextLong(1, 1L << 53);
        byte[] randomKey = new byte[16];
        RANDOM.nextBytes(randomKey);
        String key = "media/" + HexFormat.of().formatHex(randomKey);
        try {
            objects.put(key, image);
        } catch (RuntimeException ex) {
            removeAfterFailure(key, ex);
            throw ex;
        }
        try {
            db.update("INSERT INTO media_files (id, owner_id, purpose, object_key, mime_type, size_bytes, status) "
                            + "VALUES (?, ?, ?, ?, ?, ?, 'READY')",
                    id, userId, purpose, key, image.mimeType(), image.bytes().length);
        } catch (RuntimeException ex) {
            removeAfterFailure(key, ex);
            throw ex;
        }
        return new MediaUpload(id, "READY");
    }

    MediaContent read(long id, Long userId) {
        return readForActor(id,userId==null?null:new com.campus.animal.support.api.CurrentUser(userId,java.util.Set.of()));
    }
    MediaContent readForActor(long id, com.campus.animal.support.api.CurrentUser actor) {
        Long userId=actor==null?null:actor.userId();
        var media = db.query("SELECT owner_id, object_key, mime_type, purpose FROM media_files WHERE id = ? AND status = 'READY'",
                (rs, rowNum) -> new MediaRow(rs.getLong("owner_id"), rs.getString("object_key"),
                        rs.getString("mime_type"), rs.getString("purpose")), id);
        if (media.isEmpty()) {
            throw new BusinessException("NOT_FOUND", "资源不存在", HttpStatus.NOT_FOUND);
        }
        MediaRow row = media.get(0);
        boolean owner = userId != null && row.ownerId() == userId;
        boolean allowed=owner;
        if(!allowed) {
            var bindings=db.query("SELECT target_type,target_id FROM media_bindings WHERE media_id=?",
                (rs,n)->new Object[]{rs.getString(1),rs.getLong(2)},id);
            allowed=bindings.stream().anyMatch(binding->visibility.orderedStream().anyMatch(policy->
                policy.canReadPublic((String)binding[0],(Long)binding[1]) || actor!=null && policy.canReadAuthenticated(actor,(String)binding[0],(Long)binding[1])));
        }
        if (!allowed) throw new BusinessException("NOT_FOUND", "资源不存在", HttpStatus.NOT_FOUND);
        return new MediaContent(objects.get(row.key()), row.mimeType());
    }

    private void removeAfterFailure(String key, RuntimeException original) {
        try {
            objects.remove(key);
        } catch (RuntimeException cleanup) {
            original.addSuppressed(cleanup);
        }
    }

    record MediaUpload(long id, String status) {}
    record MediaContent(byte[] bytes, String mimeType) {}
    private record MediaRow(long ownerId, String key, String mimeType, String purpose) {}
}
