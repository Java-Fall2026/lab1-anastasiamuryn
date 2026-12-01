package ua.shelter.exception;

public class ApiException extends RuntimeException {

    private final int status;
    private final String userMessage;

    public ApiException(int status, String message, String userMessage) {
        super(message);
        this.status = status;
        this.userMessage = userMessage;
    }

    public int status() {
        return status;
    }

    public String userMessage() {
        return userMessage;
    }
}