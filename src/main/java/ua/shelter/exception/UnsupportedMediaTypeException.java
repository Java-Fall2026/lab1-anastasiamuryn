package ua.shelter.exception;

public class UnsupportedMediaTypeException extends ApiException {

    public UnsupportedMediaTypeException(String message, String userMessage) {
        super(415, message, userMessage);
    }
}