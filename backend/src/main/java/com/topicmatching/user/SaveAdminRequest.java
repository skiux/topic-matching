package com.topicmatching.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

record SaveAdminRequest(@NotBlank @Size(max = 50) String username) {
}
