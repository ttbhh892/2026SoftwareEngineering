package com.campus.animal.rescue.application;
import com.campus.animal.rescue.domain.RescueClue.Decision;
import jakarta.validation.constraints.*;
import java.util.List;
public final class RescueCommands {
    private RescueCommands() {}
    public enum Urgency { LOW, MEDIUM, HIGH, CRITICAL }
    public record Submit(@Positive long areaId,@NotBlank @Size(max=1000) String summary,
        @Size(max=500) String preciseLocation,@Size(max=200) String contact,
        @Size(max=9) List<@NotNull @Positive Long> mediaIds) {
        public Submit { mediaIds=mediaIds==null ? List.of() : List.copyOf(mediaIds); }
    }
    public record Verify(@NotNull Decision decision,@NotBlank @Size(max=1000) String reason,@NotNull @Min(0) Integer version) {}
    public record Assess(@NotNull Urgency urgency,@NotBlank @Size(max=1000) String facts,
        @NotBlank @Size(max=1000) String measures,@NotNull @Min(0) Integer version) {}
    public record Convert(@Positive Long animalId,@Pattern(regexp="CAT|DOG|OTHER") String species,
        @Size(max=1000) String appearance,@Size(max=100) String displayName,@NotNull @Min(0) Integer version) {}
    public record CreateCase(@Positive long animalId,@NotNull Urgency urgency,@NotBlank @Size(max=1000) String summary) {}
    public record Ref(long id) {}
    public record Status(long id,String status,int version) {}
}
