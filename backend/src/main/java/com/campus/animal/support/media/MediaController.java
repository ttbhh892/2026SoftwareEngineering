package com.campus.animal.support.media;

import com.campus.animal.support.api.CurrentUser;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/media")
class MediaController {
    private final MediaService media;

    MediaController(MediaService media) {
        this.media = media;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<MediaService.MediaUpload> upload(@AuthenticationPrincipal CurrentUser user,
            @RequestPart("file") MultipartFile file, @RequestParam("purpose") String purpose) {
        return ResponseEntity.status(HttpStatus.CREATED).body(media.upload(user.userId(), purpose, file));
    }

    @GetMapping("/{id}")
    ResponseEntity<byte[]> read(@PathVariable long id, @AuthenticationPrincipal CurrentUser user) {
        var result = media.read(id, user == null ? null : user.userId());
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(result.mimeType()))
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(result.bytes());
    }
}
