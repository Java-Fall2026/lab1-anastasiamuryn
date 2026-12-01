package ua.shelter.exception;

import jakarta.validation.ConstraintViolation;

import java.util.List;
import java.util.Set;

public class RequestValidationException extends ApiException {

    private final transient List<ConstraintViolation<?>> violations;

    public RequestValidationException(Set<? extends ConstraintViolation<?>> violations) {
        super(400, "Request body failed validation, violations: " + violations.size(),
                "Тіло запиту не пройшло валідацію");
        this.violations = List.copyOf(violations);
    }

    public List<ConstraintViolation<?>> violations() {
        return violations;
    }
}