package com.suraj.groundly.documentprocessing.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * A teammate to share a collection with.
 *
 * @param email the sign-in email they use on this platform
 */
public record CollectionShareRequest(@NotBlank @Email @Size(max = 320) String email) {}
