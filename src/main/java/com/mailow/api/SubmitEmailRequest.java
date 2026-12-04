package com.mailow.api;

import com.mailow.model.ContentType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SubmitEmailRequest(
        @NotBlank @Email String from,
        @NotEmpty List<@NotBlank @Email String> to,
        List<@NotBlank @Email String> cc,
        List<@NotBlank @Email String> bcc,
        @NotBlank @Size(max = 998) String subject,
        @NotBlank String body,
        ContentType contentType) {
}
