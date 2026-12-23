package com.topicmatching.quota;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** @param overrides majors that are not listed keep their quota */
record UpdateMajorQuotasRequest(@NotEmpty List<@NotNull @Valid MajorOverride> overrides,
        @NotBlank @Size(max = 500) String reason) {
}
