package com.social.bookshare.dto.request;

import java.time.LocalDateTime;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

public record BookLocationBatchRequest(
    @NotEmpty @Size(max=500) List<@NotNull @Valid ExpectedBook> books,
    @NotNull @Positive Long targetPlaceId,
    @NotNull Mode mode,
    @NotNull @Valid HandoffPlaceRequest expectedTarget,
    @Size(max=120) String areaLabel,
    @NotNull Boolean confirmExactDisclosure) {
    public enum Mode { STORAGE, HANDOFF, BOTH }
    public record ExpectedBook(@NotNull @Positive Long id,@NotNull LocalDateTime updatedAt) {}
}
