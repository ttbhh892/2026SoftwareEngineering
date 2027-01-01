package com.campus.animal.support.media;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.campus.animal.animal.application.AnimalClueApplicationService;
import com.campus.animal.animal.application.ClueCommands;
import com.campus.animal.animal.domain.*;
import com.campus.animal.support.api.CurrentUser;
import com.campus.animal.support.web.BusinessException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@SpringBootTest(properties={
    "spring.datasource.url=${CAMPUS_TEST_DB_URL:jdbc:tc:mysql:8.4:///campus_test}",
    "spring.datasource.username=${CAMPUS_TEST_DB_USER:test}",
    "spring.datasource.password=${CAMPUS_TEST_DB_PASSWORD:test}"})
class MediaIntegrationTests {
    @Autowired MediaService media;
    @Autowired AnimalClueApplicationService clues;
    @Autowired OrphanMediaCleanup cleanup;
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @MockitoBean MediaObjectStore objects;
    long ownerId, otherId, areaId;

    @BeforeEach void seed() {
        ownerId=IdWorker.getId(); otherId=IdWorker.getId(); areaId=IdWorker.getId();
        db.update("INSERT INTO users(id,username,password_hash,nickname,status) VALUES(?,?,'test-only','测试','ACTIVE')",
                ownerId,"media-owner-"+ownerId);
        db.update("INSERT INTO users(id,username,password_hash,nickname,status) VALUES(?,?,'test-only','测试','ACTIVE')",
                otherId,"media-other-"+otherId);
        db.update("INSERT INTO activity_areas(id,public_name) VALUES(?,'测试模糊区域')",areaId);
    }

    @Test void bindingRejectsOtherOwnerAndPublishedClueControlsGuestRead() throws Exception {
        byte[] png = image();
        long id = media.upload(ownerId,"ANIMAL_CLUE",file("photo.png","image/png",png)).id();
        when(objects.get(any())).thenReturn(png);
        assertThatThrownBy(() -> media.read(id, otherId)).isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("NOT_FOUND");
        assertThatThrownBy(() -> clues.create(new CurrentUser(otherId,Set.of("USER")), command(id),
                UUID.randomUUID().toString(), "media-test"))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo("MEDIA_FORBIDDEN");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM media_bindings WHERE media_id=?",Integer.class,id)).isZero();

        var actor = new CurrentUser(ownerId, Set.of("USER"));
        long clueId = clues.create(actor,command(id),UUID.randomUUID().toString(),"media-test").id();
        assertThatThrownBy(() -> media.read(id,null)).isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("NOT_FOUND");
        var admin = new CurrentUser(ownerId, Set.of("ADMIN"));
        clues.review(admin,clueId,new ClueCommands.Review(ReviewDecision.RECOMMEND_CREATE_ANIMAL,null,"已核实",0),"media-test");
        clues.approve(admin,clueId,new ClueCommands.Approve(ApprovalDecision.APPROVE_CREATE_ANIMAL,null,null,1,Species.CAT,null),"media-test");
        assertThat(media.read(id,null).bytes()).isEqualTo(png);
        db.update("UPDATE media_files SET created_at = DATE_SUB(NOW(), INTERVAL 2 DAY) WHERE id=?",id);
        cleanup.clean();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM media_files WHERE id=?",Integer.class,id)).isEqualTo(1);
    }

    @Test void orphanCleanupAndSpoofedFileChecks() throws Exception {
        byte[] png = image();
        mvc.perform(get("/api/v1/activity-areas")).andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                        .contains("测试模糊区域").doesNotContain("geofence_ciphertext", "privacyLevel"));
        assertThatThrownBy(() -> media.upload(ownerId,"ANIMAL_CLUE",file("photo.exe","image/png",png)))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo("INVALID_IMAGE");
        assertThatThrownBy(() -> media.upload(ownerId,"ANIMAL_CLUE",file("photo.png","application/octet-stream",png)))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo("INVALID_IMAGE");
        assertThatThrownBy(() -> media.upload(ownerId,"ANIMAL_CLUE",file("photo.png","image/png",new byte[ImageSanitizer.MAX_BYTES+1])))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo("PAYLOAD_TOO_LARGE");
        long privateId=media.upload(ownerId,"ADOPTION_PRIVATE",file("private.png","image/png",png)).id();
        assertThatThrownBy(() -> media.read(privateId,otherId)).isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("NOT_FOUND");
        assertThatThrownBy(() -> clues.create(new CurrentUser(ownerId,Set.of("USER")), command(privateId),
                UUID.randomUUID().toString(), "media-test"))
                .isInstanceOf(BusinessException.class).extracting("code").isEqualTo("MEDIA_NOT_READY");
        long id=media.upload(ownerId,"ANIMAL_CLUE",file("photo.png","image/png",png)).id();
        String key=db.queryForObject("SELECT object_key FROM media_files WHERE id=?",String.class,id);
        db.update("UPDATE media_files SET created_at = DATE_SUB(NOW(), INTERVAL 2 DAY) WHERE id=?",id);
        cleanup.clean();
        verify(objects).remove(key);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM media_files WHERE id=?",Integer.class,id)).isZero();
    }

    @Test void pendingAnimalPhotoIsReadableOnlyByAuthorizedReviewers() throws Exception {
        byte[] png=image(); long mediaId=media.upload(ownerId,"ANIMAL_CLUE",file("photo.png","image/png",png)).id();
        when(objects.get(any())).thenReturn(png);
        long clueId=clues.create(new CurrentUser(ownerId,Set.of("USER")),command(mediaId),UUID.randomUUID().toString(),"review-media").id();
        var reviewer=new CurrentUser(otherId,Set.of("VOLUNTEER"));
        assertThat(media.readForActor(mediaId,reviewer).bytes()).isEqualTo(png);
        assertThatThrownBy(()->media.readForActor(mediaId,new CurrentUser(otherId,Set.of("USER")))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(()->media.read(mediaId,null)).isInstanceOf(BusinessException.class);
        clues.review(reviewer,clueId,new ClueCommands.Review(ReviewDecision.RECOMMEND_CREATE_ANIMAL,null,"现场核实",0),"review-media");
        assertThat(media.readForActor(mediaId,reviewer).bytes()).isEqualTo(png);
        assertThatThrownBy(()->media.readForActor(mediaId,new CurrentUser(otherId+1,Set.of("VOLUNTEER")))).isInstanceOf(BusinessException.class);
        assertThat(media.readForActor(mediaId,new CurrentUser(otherId,Set.of("ADMIN"))).bytes()).isEqualTo(png);
    }

    private ClueCommands.Create command(long mediaId) {
        return new ClueCommands.Create(areaId,"照片线索",Instant.parse("2026-01-01T00:00:00Z"),List.of(mediaId));
    }
    private static MockMultipartFile file(String name,String type,byte[] bytes) {
        return new MockMultipartFile("file",name,type,bytes);
    }
    private static byte[] image() throws Exception {
        var out=new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2,2,BufferedImage.TYPE_INT_RGB),"png",out);
        return out.toByteArray();
    }
}
