package com.arimar.gwent.ingameservice.exception;

import com.arimar.gwent.common.exception.ErrorDTO;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import java.util.Arrays;
import java.util.stream.Collectors;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @Value("${spring.application.name}")
    private String serviceOrigin;

    @ExceptionHandler(ResponseStatusException.class)
    public ErrorDTO responseStatus(ResponseStatusException ex, HttpServletResponse response) {
        HttpStatusCode status = ex.getStatusCode();
        response.setStatus(status.value());
        return ErrorDTO.builder()
                .serviceOrigin(serviceOrigin)
                .status(status)
                .message(ex.getReason() != null ? ex.getReason() : ex.getMessage())
                .build();
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorDTO dataIntegrity(DataIntegrityViolationException ex) {
        return ErrorDTO.builder()
                .serviceOrigin(serviceOrigin)
                .status(HttpStatus.CONFLICT)
                .message("Data integrity violation")
                .build();
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorDTO typeMismatch(MethodArgumentTypeMismatchException ex) {
        String allowed = ex.getRequiredType() != null && ex.getRequiredType().isEnum()
                ? " Valores permitidos: " + java.util.Arrays.toString(ex.getRequiredType().getEnumConstants())
                : "";
        return ErrorDTO.builder()
                .serviceOrigin(serviceOrigin)
                .status(HttpStatus.BAD_REQUEST)
                .message("Valor inválido '" + ex.getValue() + "' para el parámetro '" + ex.getName() + "'." + allowed)
                .build();
    }

    /** Campos @NotNull / @NotBlank del body inválidos (DT-19, PC-02 / PC-06). */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorDTO validation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
                .collect(Collectors.joining(", "));
        return ErrorDTO.builder()
                .serviceOrigin(serviceOrigin)
                .status(HttpStatus.BAD_REQUEST)
                .message(message.isBlank() ? "Invalid request body" : message)
                .build();
    }

    /** Body ilegible: JSON roto o un valor que no existe en un enum (DT-19, PC-07). */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorDTO unreadable(HttpMessageNotReadableException ex) {
        String message = "Malformed request body";
        if (ex.getCause() instanceof InvalidFormatException ife
                && ife.getTargetType() != null && ife.getTargetType().isEnum()) {
            String campo = ife.getPath().isEmpty() ? "?" : ife.getPath().get(ife.getPath().size() - 1).getFieldName();
            message = "Valor inválido '" + ife.getValue() + "' para el campo '" + campo + "'. Valores permitidos: "
                    + Arrays.toString(ife.getTargetType().getEnumConstants());
        }
        return ErrorDTO.builder()
                .serviceOrigin(serviceOrigin)
                .status(HttpStatus.BAD_REQUEST)
                .message(message)
                .build();
    }

    /** Ruta inexistente: 404 en lugar del 500 del handler genérico. */
    @ExceptionHandler(NoResourceFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ErrorDTO notFound(NoResourceFoundException ex) {
        return ErrorDTO.builder()
                .serviceOrigin(serviceOrigin)
                .status(HttpStatus.NOT_FOUND)
                .message("Resource not found: " + ex.getResourcePath())
                .build();
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    @ResponseStatus(HttpStatus.METHOD_NOT_ALLOWED)
    public ErrorDTO methodNotAllowed(HttpRequestMethodNotSupportedException ex) {
        return ErrorDTO.builder()
                .serviceOrigin(serviceOrigin)
                .status(HttpStatus.METHOD_NOT_ALLOWED)
                .message("Method " + ex.getMethod() + " not supported")
                .build();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ErrorDTO illegalArgument(IllegalArgumentException ex) {
        return ErrorDTO.builder()
                .serviceOrigin(serviceOrigin)
                .status(HttpStatus.BAD_REQUEST)
                .message(ex.getMessage())
                .build();
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ErrorDTO generic(Exception ex) {
        log.error("Unhandled exception", ex);
        return ErrorDTO.builder()
                .serviceOrigin(serviceOrigin)
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .message("Internal server error")
                .build();
    }
}
