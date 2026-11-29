package com.global.ct.frameinventory.frame;

import com.global.ct.frameinventory.common.CurrentUser;
import com.global.ct.frameinventory.common.RequestCorrelationFilter;
import com.global.ct.frameinventory.frame.search.InvalidSearchParameter;
import com.global.ct.frameinventory.frame.search.SearchUnavailableException;
import com.global.ct.frameinventory.importing.CsvHeaderValidationException;
import com.global.ct.frameinventory.importing.ImportFileTooLargeException;
import com.global.ct.frameinventory.importing.ImportJobNotFoundException;
import com.global.ct.frameinventory.importing.ImportQueueFullException;
import com.global.ct.frameinventory.importing.ImportTooManyRowsException;
import com.global.ct.frameinventory.importing.InvalidCsvContentException;
import com.global.ct.frameinventory.importing.InvalidImportFileNameException;
import com.global.ct.frameinventory.importing.MultipleImportFilesException;
import java.net.URI;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.slf4j.MDC;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
class ApiProblemAdvice extends ResponseEntityExceptionHandler {

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException exception, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        return response(problem(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST",
                "Malformed request", "Send a JSON object with the declared fields and types."), headers);
    }

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(
            TypeMismatchException exception, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        if (exception instanceof MethodArgumentTypeMismatchException mismatch
                && mismatch.getParameter().hasParameterAnnotation(RequestParam.class)) {
            return response(invalidQueryParameter(mismatch.getName(), "Supply a valid value for this parameter."),
                    headers);
        }
        return response(invalidParameter(request), headers);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException exception, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        if (exception.isForReturnValue()) {
            return super.handleHandlerMethodValidationException(exception, headers, status, request);
        }
        for (var result : exception.getValueResults()) {
            RequestParam parameter = result.getMethodParameter().getParameterAnnotation(RequestParam.class);
            if (parameter != null) {
                String message = result.getResolvableErrors().getFirst().getDefaultMessage();
                return response(invalidQueryParameter(parameter.name(), message), headers);
            }
        }
        if (!exception.getValueResults().isEmpty()) {
            return response(invalidParameter(request), headers);
        }
        List<FieldError> bodyErrors = exception.getBeanResults().stream()
                .flatMap(errors -> errors.getFieldErrors().stream())
                .toList();
        return response(validationProblem(fieldViolations(bodyErrors)), headers);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        return response(validationProblem(fieldViolations(exception.getFieldErrors())), headers);
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestPart(
            MissingServletRequestPartException exception, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        return response(problem(HttpStatus.BAD_REQUEST, "IMPORT_FILE_REQUIRED",
                "Import file is required", "Send one CSV file in the file multipart field."), headers);
    }

    @ExceptionHandler(MultipleImportFilesException.class)
    ProblemDetail multipleImportFiles() {
        return problem(HttpStatus.BAD_REQUEST, "IMPORT_FILE_COUNT_INVALID",
                "Too many import files", "Send one CSV file in the file multipart field.");
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
            MaxUploadSizeExceededException exception, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        return response(importFileTooLarge(), headers);
    }

    @ExceptionHandler(FrameValidationException.class)
    ProblemDetail invalidFrame(FrameValidationException exception) {
        return validationProblem(List.of(new FieldViolation(
                exception.field(), exception.code(), exception.getMessage())));
    }

    @ExceptionHandler(CsvHeaderValidationException.class)
    ProblemDetail invalidCsvHeader(CsvHeaderValidationException exception) {
        ProblemDetail problem = problem(HttpStatus.UNPROCESSABLE_ENTITY, "CSV_HEADER_INVALID",
                "CSV header is invalid", "The CSV header does not match the supported import format.");
        problem.setProperty("errors", exception.issues().stream()
                .map(issue -> new FieldViolation(issue.field(), issue.code(), issue.message()))
                .toList());
        return problem;
    }

    @ExceptionHandler(InvalidCsvContentException.class)
    ProblemDetail invalidCsvContent() {
        return problem(HttpStatus.UNPROCESSABLE_ENTITY, "CSV_INVALID", "CSV could not be read",
                "Upload a UTF-8 CSV file with valid CSV syntax.");
    }

    @ExceptionHandler(UnknownFormatException.class)
    ProblemDetail unknownFormat() {
        return validationProblem(List.of(new FieldViolation(
                "format.formatCode", "UNKNOWN_FORMAT", "must identify an existing format definition")));
    }

    @ExceptionHandler(CurrentUser.InvalidActorException.class)
    ProblemDetail invalidActor() {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_ACTOR", "Invalid acting user",
                "When supplied, X-User must contain one nonblank value of at most 100 characters.");
    }

    @ExceptionHandler(FrameHistoryQuery.InvalidParameterException.class)
    ProblemDetail invalidHistoryParameter(FrameHistoryQuery.InvalidParameterException exception) {
        return invalidQueryParameter(exception.parameter(), exception.getMessage());
    }

    @ExceptionHandler(InvalidSearchParameter.class)
    ProblemDetail invalidSearchParameter(InvalidSearchParameter exception) {
        return invalidQueryParameter(exception.parameter(), exception.getMessage());
    }

    @ExceptionHandler(SearchUnavailableException.class)
    ProblemDetail searchUnavailable() {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "SEARCH_UNAVAILABLE",
                "Search is temporarily unavailable", "Try the search again shortly.");
    }

    @ExceptionHandler(ImportFileTooLargeException.class)
    ProblemDetail importFileTooLargeException() {
        return importFileTooLarge();
    }

    @ExceptionHandler(ImportTooManyRowsException.class)
    ProblemDetail tooManyImportRows(ImportTooManyRowsException exception) {
        return problem(HttpStatus.UNPROCESSABLE_ENTITY, "TOO_MANY_ROWS", "CSV has too many rows",
                exception.getMessage());
    }

    @ExceptionHandler(InvalidImportFileNameException.class)
    ProblemDetail invalidImportFileName() {
        return problem(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_FILE_NAME",
                "Import file name is invalid",
                "Use a base file name of at most 255 characters with no control characters.");
    }

    @ExceptionHandler(ImportQueueFullException.class)
    ProblemDetail importQueueFull() {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "IMPORT_QUEUE_FULL",
                "Import queue is full", "Try the import again after an existing job has completed.");
    }

    @ExceptionHandler(ImportJobNotFoundException.class)
    ProblemDetail importJobNotFound() {
        return problem(HttpStatus.NOT_FOUND, "IMPORT_JOB_NOT_FOUND", "Import job not found",
                "No import job exists with this ID.");
    }

    @ExceptionHandler(FrameNotFoundException.class)
    ProblemDetail frameNotFound() {
        return problem(HttpStatus.NOT_FOUND, "FRAME_NOT_FOUND", "Frame not found",
                "No frame exists with this frame ID.");
    }

    @ExceptionHandler(FrameEntityTags.MissingIfMatchException.class)
    ProblemDetail missingIfMatch() {
        return problem(HttpStatus.PRECONDITION_REQUIRED, "PRECONDITION_REQUIRED", "Precondition required",
                "Send the frame's ETag in If-Match.");
    }

    @ExceptionHandler(FrameEntityTags.InvalidIfMatchException.class)
    ProblemDetail invalidIfMatch() {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_PRECONDITION", "Invalid precondition",
                "Send one or more quoted entity tags in If-Match. Wildcards are unsupported.");
    }

    @ExceptionHandler(FrameVersionConflictException.class)
    ProblemDetail frameVersionConflict() {
        return problem(HttpStatus.PRECONDITION_FAILED, "FRAME_VERSION_CONFLICT", "Frame version conflict",
                "Fetch the current frame and reconcile the changes before trying again.");
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail unexpectedFailure(Exception exception) {
        StackTraceElement[] stack = exception.getStackTrace();
        logger.error("Unexpected API failure " + exception.getClass().getName()
                + (stack.length > 0 ? " at " + stack[0] : ""));
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "Internal server error", "An unexpected error prevented the request from completing.");
    }

    @Override
    protected ResponseEntity<Object> createResponseEntity(
            Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (body instanceof ProblemDetail problem) {
            if (problem.getProperties() == null || !problem.getProperties().containsKey("code")) {
                problem.setProperty("code", "HTTP_" + status.value());
            }
            correlate(problem);
        }
        return super.createResponseEntity(body, headers, status, request);
    }

    private static List<FieldViolation> fieldViolations(List<FieldError> errors) {
        return errors.stream()
                .map(error -> new FieldViolation(error.getField(), fieldCode(error), error.getDefaultMessage()))
                .sorted(Comparator.comparing(FieldViolation::field).thenComparing(FieldViolation::code))
                .toList();
    }

    private static String fieldCode(FieldError error) {
        return switch (error.getCode()) {
            case "NonBlankValue", "NotBlank", "NotNull" -> "REQUIRED";
            case "Size" -> "INVALID_LENGTH";
            case "DecimalPrecision", "Digits" -> "INVALID_PRECISION";
            case "DecimalMax", "DecimalMin", "Max", "Min", "PositiveOrZero" -> "OUT_OF_RANGE";
            case null, default -> "INVALID_VALUE";
        };
    }

    private static ProblemDetail validationProblem(List<FieldViolation> errors) {
        ProblemDetail problem = problem(HttpStatus.UNPROCESSABLE_ENTITY, "FRAME_VALIDATION_FAILED",
                "Request validation failed", "One or more fields are invalid.");
        problem.setType(URI.create("urn:frame-inventory:problem:validation-failed"));
        problem.setProperty("errors", errors);
        return problem;
    }

    private static ProblemDetail invalidParameter(WebRequest request) {
        String parameter = request.getDescription(false).contains("/api/imports/")
                ? "import job ID"
                : "frame ID";
        return problem(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", "Invalid request parameter",
                "The " + parameter + " must be a positive 64-bit integer.");
    }

    private static ProblemDetail invalidQueryParameter(String name, String message) {
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", "Invalid query parameter", message);
        problem.setProperty("errors", List.of(new FieldViolation(name, "INVALID_PARAMETER", message)));
        return problem;
    }

    private static ProblemDetail importFileTooLarge() {
        return problem(HttpStatus.PAYLOAD_TOO_LARGE, "IMPORT_FILE_TOO_LARGE",
                "Import file is too large", "The CSV file must not exceed 10 MiB.");
    }

    private static ProblemDetail problem(
            HttpStatus status, String code, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create("urn:frame-inventory:problem:"
                + code.toLowerCase(Locale.ROOT).replace('_', '-')));
        problem.setTitle(title);
        problem.setProperty("code", code);
        correlate(problem);
        return problem;
    }

    private static void correlate(ProblemDetail problem) {
        String requestId = MDC.get(RequestCorrelationFilter.MDC_KEY);
        if (requestId != null) {
            problem.setProperty("traceId", requestId);
        }
    }

    private static ResponseEntity<Object> response(ProblemDetail problem, HttpHeaders headers) {
        HttpHeaders problemHeaders = new HttpHeaders();
        problemHeaders.putAll(headers);
        problemHeaders.setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        return new ResponseEntity<>(problem, problemHeaders, problem.getStatus());
    }

    private record FieldViolation(String field, String code, String message) {
    }
}
