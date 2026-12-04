package com.mailow.service;

import java.util.UUID;

public class EmailNotFoundException extends RuntimeException {

    public EmailNotFoundException(UUID id) {
        super("No email found with id " + id);
    }
}
