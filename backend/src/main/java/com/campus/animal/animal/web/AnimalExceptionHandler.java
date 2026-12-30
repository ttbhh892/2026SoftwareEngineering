package com.campus.animal.animal.web;

import com.campus.animal.animal.domain.DomainViolation;
import com.campus.animal.support.web.ErrorResponse;
import java.util.List;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice(basePackageClasses=AnimalController.class)
@Order(-1)
public class AnimalExceptionHandler {
    @ExceptionHandler(DomainViolation.class)
    ResponseEntity<ErrorResponse> domain(DomainViolation ex,HttpServletRequest request) {
        int status=ex.code().endsWith("CONFLICT") ? 409 : 422;
        return ResponseEntity.status(status).body(new ErrorResponse(ex.code(),ex.getMessage(),
                AnimalClueController.requestId(request),List.of()));
    }
}
