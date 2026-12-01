package ua.shelter.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import ua.shelter.exception.BadRequestException;
import ua.shelter.exception.RequestValidationException;
import ua.shelter.exception.UnsupportedMediaTypeException;

import java.io.IOException;
import java.util.Objects;
import java.util.Set;

public class JsonSupport {

    private static final String JSON_TYPE = "application/json";

    private final ObjectMapper mapper;
    private final Validator validator;

    public JsonSupport(ObjectMapper mapper, Validator validator) {
        this.mapper = Objects.requireNonNull(mapper, "Mapper must not be null");
        this.validator = Objects.requireNonNull(validator, "Validator must not be null");
    }

    public <T> T readValid(HttpServletRequest request, Class<T> type) throws IOException {
        requireJsonContentType(request);
        T body = mapper.readValue(request.getInputStream(), type);
        if (body == null) {
            throw new BadRequestException("Request body must not be null", "Тіло запиту не може бути порожнім");
        }
        Set<ConstraintViolation<T>> violations = validator.validate(body);
        if (!violations.isEmpty()) {
            throw new RequestValidationException(violations);
        }
        return body;
    }

    public <T> void write(HttpServletResponse response, int status, T body) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json; charset=UTF-8");
        mapper.writeValue(response.getOutputStream(), body);
    }

    private void requireJsonContentType(HttpServletRequest request) {
        String contentType = request.getContentType();
        if (contentType == null) {
            throw new UnsupportedMediaTypeException("Content-Type header is missing",
                    "Потрібен заголовок Content-Type: application/json");
        }
        String mediaType = contentType.split(";")[0].trim();
        if (!JSON_TYPE.equalsIgnoreCase(mediaType)) {
            throw new UnsupportedMediaTypeException("Unsupported Content-Type: " + contentType,
                    "Підтримується лише Content-Type: application/json");
        }
    }
}