package ua.shelter.exception;

public class NotFoundException extends ApiException {

    public NotFoundException(String message, String userMessage) {
        super(404, message, userMessage);
    }
}