package com.mailow.api;

import java.util.List;

public record EmailPageResponse(List<EmailResponse> items, int page, int size, long totalItems, int totalPages) {
}
