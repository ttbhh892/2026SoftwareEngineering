package com.campus.animal.support.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.campus.animal.support.web.BusinessException;
import com.campus.animal.support.api.MediaVisibilityPort;
import org.springframework.beans.factory.ObjectProvider;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class MediaServiceTests {
    @Test
    void anonymousReaderCannotInspectUnboundMedia() {
        var db = mock(JdbcTemplate.class);
        var objects = mock(MediaObjectStore.class);
        @SuppressWarnings("unchecked")
        var visibility = (ObjectProvider<MediaVisibilityPort>) mock(ObjectProvider.class);
        var media = new MediaService(db, objects, visibility);

        var error = assertThrows(BusinessException.class, () -> media.read(123, null));

        assertEquals("NOT_FOUND", error.code());
        verifyNoInteractions(objects);
    }
}
