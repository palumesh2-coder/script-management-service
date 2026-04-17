package com.mastercard.mfn.configuration.exception;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.WebRequest;

import java.nio.file.AccessDeniedException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@ControllerAdvice
public class EntityManagementExceptionHandler {

    public static final String STATUS = "status";
    public static final String MESSAGE = "message";
    public static final String ERRORS = "Errors";

    @ExceptionHandler(UnProcessableEntityException.class)
    public ResponseEntity<Object> unProcessableEntityException(UnProcessableEntityException ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put(ERRORS, ex.getErrors());
        body.put(MESSAGE, ex.getMessage());
        body.put(STATUS, ex.httpStatus);

        return new ResponseEntity<>(body, HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<Object> handleNotFoundException(NotFoundException ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put(ERRORS, ex.getErrors());
        body.put(MESSAGE, ex.getMessage());
        body.put(STATUS, ex.httpStatus);

        return new ResponseEntity<>(body, HttpStatus.NOT_FOUND);
    }

    @ExceptionHandler(InternalServerException.class)
    public ResponseEntity<Object> handleInternalServerException(InternalServerException ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put(ERRORS, ex.getMessage());
        body.put(MESSAGE, ex.getMessage());
        body.put(STATUS, HttpStatus.INTERNAL_SERVER_ERROR);

        return new ResponseEntity<>(body, HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @ExceptionHandler(DuplicateEntityException.class)
    public ResponseEntity<Object> handleDuplicateEntityException(DuplicateEntityException ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put(ERRORS, ex.getErrors());
        body.put(MESSAGE, ex.getMessage());
        body.put(STATUS, ex.httpStatus);

        return new ResponseEntity<>(body, HttpStatus.CONFLICT);
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<Object> handleBadRequestException(BadRequestException ex) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put(ERRORS, ex.getErrors());
        body.put(MESSAGE, ex.getMessage());
        body.put(STATUS, ex.httpStatus);

        return new ResponseEntity<>(body, HttpStatus.BAD_REQUEST);
    }

    @ExceptionHandler(value = AccessDeniedException.class)
    public ResponseEntity<Object> handleAccessDeniedException(
            AccessDeniedException accessDeniedException) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put(
                ERRORS,
                new ErrorList(
                        Collections.singletonList(
                                new Error(
                                        HttpStatus.valueOf(403).toString(),
                                        accessDeniedException.getMessage(),
                                        null,
                                        false,
                                        null,
                                        HttpStatus.FORBIDDEN.value()))));
        body.put(MESSAGE, accessDeniedException.getMessage());
        body.put(STATUS, HttpStatus.FORBIDDEN);
        return new ResponseEntity<>(body, HttpStatus.FORBIDDEN);
    }

    @ExceptionHandler(value = UnAuthorizedException.class)
    public ResponseEntity<Object> handleUnAuthorizedException(
            UnAuthorizedException unAuthorizedException) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put(
                ERRORS,
                new ErrorList(
                        Collections.singletonList(
                                new Error(
                                        HttpStatus.valueOf(401).toString(),
                                        unAuthorizedException.getMessage(),
                                        unAuthorizedException.getSource(),
                                        false,
                                        null,
                                        HttpStatus.UNAUTHORIZED.value()))));
        body.put(MESSAGE, unAuthorizedException.getMessage());
        body.put(STATUS, HttpStatus.UNAUTHORIZED);
        return new ResponseEntity<>(body, HttpStatus.UNAUTHORIZED);
    }

    @ExceptionHandler(value = MethodArgumentNotValidException.class)
    public ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpHeaders headers,
            HttpStatus status,
            WebRequest request) {
        List<Error> errorsList = new ArrayList<>();
        Map<String, Object> body = new HashMap<>();
        ex.getBindingResult()
                .getAllErrors()
                .forEach(
                        error -> {
                            String fieldName = ((FieldError) error).getField();
                            String errorMessage = error.getDefaultMessage();

                            Error err =
                                    new Error(
                                            HttpStatus.valueOf(400).toString(),
                                            errorMessage,
                                            null,
                                            false,
                                            Collections.singletonList(new ErrorDetail(fieldName, errorMessage)),
                                            HttpStatus.BAD_REQUEST.value());
                            errorsList.add(err);
                        });
        body.put(ERRORS, new ErrorList(errorsList));
        body.put(MESSAGE, ex.getMessage());
        body.put(STATUS, HttpStatus.BAD_REQUEST.value());
        return new ResponseEntity<>(body, HttpStatus.BAD_REQUEST);
    }
}
