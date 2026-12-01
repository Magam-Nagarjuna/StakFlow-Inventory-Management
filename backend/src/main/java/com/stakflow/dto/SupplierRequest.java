package com.stakflow.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SupplierRequest(
        @NotBlank(message = "Supplier name is required")
        @Size(max = 200, message = "Supplier name must not exceed 200 characters")
        String name,

        @Size(max = 150, message = "Contact person must not exceed 150 characters")
        String contactPerson,

        @Email(message = "Invalid email format")
        @Size(max = 255, message = "Email must not exceed 255 characters")
        String email,

        @Size(max = 50, message = "Phone must not exceed 50 characters")
        String phone,

        @Size(max = 500, message = "Address must not exceed 500 characters")
        String address
) {
}
