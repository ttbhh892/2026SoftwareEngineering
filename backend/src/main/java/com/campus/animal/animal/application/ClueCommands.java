package com.campus.animal.animal.application;

import com.campus.animal.animal.domain.*;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

public final class ClueCommands {
    private ClueCommands() {}
    public record Create(@Positive long areaId, @NotBlank @Size(max=1000) String appearance,
            @NotNull @PastOrPresent Instant foundAt,
            @Size(max=9) List<@NotNull @Positive Long> mediaIds) {
        public Create { mediaIds = mediaIds == null ? List.of() : List.copyOf(mediaIds); }
    }
    public record Review(@NotNull ReviewDecision decision, @Positive Long targetAnimalId,
            @Size(max=1000) String note, @NotNull @Min(0) Integer version) {}
    public record Approve(@NotNull ApprovalDecision decision, @Positive Long targetAnimalId,
            @Size(max=1000) String reason, @NotNull @Min(0) Integer version,
            Species species, @Size(max=100) String displayName) {}
    public record ResourceRef(long id) {}
    public record StatusResult(long id, ClueStatus status, int version) {}
}
