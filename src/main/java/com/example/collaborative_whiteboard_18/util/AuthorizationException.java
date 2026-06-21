package com.example.collaborative_whiteboard_18.util;

/**
 * Thrown when an authenticated caller lacks the role/permission required for a
 * protected action, or when the meeting state forbids the action. Mapped to
 * HTTP 403 by {@link GlobalExceptionHandler}.
 */
public class AuthorizationException extends RuntimeException {
    public AuthorizationException(String message) {
        super(message);
    }
}
