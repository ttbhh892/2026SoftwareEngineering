package com.campus.animal.animal.application;

import com.campus.animal.support.web.BusinessException;
import org.springframework.http.HttpStatus;

public record PageQuery(int page, int size, boolean ascending) {
    public static PageQuery of(int page, int size, String sort) {
        if (page < 0 || size < 1 || size > 100
                || !("createdAt,asc".equals(sort) || "createdAt,desc".equals(sort)))
            throw new BusinessException("INVALID_REQUEST", "分页或排序参数不合法", HttpStatus.BAD_REQUEST);
        return new PageQuery(page, size, "createdAt,asc".equals(sort));
    }
    public long offset() { return (long) page * size; }
}
