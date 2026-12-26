package com.buddy.eldercompanion.sos.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record EmergencyContactRequest(
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Size(max = 30) String phone,
        @Size(max = 50) String relationship,
        // Optional (empty means none). The pattern also refuses spaces and line breaks, which could add mail headers.
        @Email @Size(max = 254) @Pattern(regexp = "^$|[^\\s]+@[^\\s]+", message = "must be a valid email address") String email
) {
}
