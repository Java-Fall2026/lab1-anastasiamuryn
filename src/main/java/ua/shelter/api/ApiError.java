package ua.shelter.api;

import java.util.List;

public record ApiError(int status, String error, String message, String path, List<Violation> violations) {

    public record Violation(String field, String message) {
    }

    public ApiError {
        violations = violations == null ? List.of() : List.copyOf(violations);
    }

    public static ApiError of(int status, String message, String path) {
        return new ApiError(status, reasonOf(status), message, path, List.of());
    }

    public static ApiError of(int status, String message, String path, List<Violation> violations) {
        return new ApiError(status, reasonOf(status), message, path, violations);
    }

    private static String reasonOf(int status) {
        return switch (status) {
            case 400 -> "Bad Request";
            case 404 -> "Not Found";
            case 405 -> "Method Not Allowed";
            case 409 -> "Conflict";
            case 415 -> "Unsupported Media Type";
            case 500 -> "Internal Server Error";
            default -> "Error";
        };
    }
}