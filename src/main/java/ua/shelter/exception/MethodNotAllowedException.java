package ua.shelter.exception;

public class MethodNotAllowedException extends ApiException {

    public MethodNotAllowedException(String message, String userMessage) {
        super(405, message, userMessage);
    }
}