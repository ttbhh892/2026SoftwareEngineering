package com.campus.animal.animal.domain;

public class DomainViolation extends RuntimeException {
    private final String code;
    public DomainViolation(String code, String message) { super(message); this.code = code; }
    public String code() { return code; }
}
