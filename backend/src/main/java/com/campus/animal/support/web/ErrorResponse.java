package com.campus.animal.support.web;

import java.util.List;

public record ErrorResponse(
        String code,
        String message,
        String requestId,
        List<ErrorDetail> details) {

    public ErrorResponse {
        details = List.copyOf(details);
    }

    public record ErrorDetail(String field, String reason) {
    }
}
