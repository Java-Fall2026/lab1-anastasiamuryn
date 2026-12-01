package ua.shelter.exception;

public class BadRequestException extends ApiException {

    public BadRequestException(String message, String userMessage) {
        super(400, message, userMessage);
    }
}