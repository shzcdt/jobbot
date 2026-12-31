package io.github.shzcdt.jobbot.api;

import io.github.shzcdt.jobbot.domain.BusinessConflictException;
import io.github.shzcdt.jobbot.service.OrderAccessException;
import io.github.shzcdt.jobbot.service.OrderNotFoundException;
import io.github.shzcdt.jobbot.service.ReviewService;
import io.github.shzcdt.jobbot.wallet.InsufficientFundsException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class ApiErrors {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidBody(MethodArgumentNotValidException exception) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Request body failed validation");
        List<Map<String, String>> errors = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> Map.of("field", error.getField(), "message",
                        Objects.toString(error.getDefaultMessage(), "invalid")))
                .toList();
        problem.setProperty("errors", errors);
        return problem;
    }

    @ExceptionHandler({ResourceNotFoundException.class, OrderNotFoundException.class})
    ProblemDetail notFound() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Resource not found");
    }

    @ExceptionHandler(OrderAccessException.class)
    ProblemDetail forbidden(OrderAccessException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail invalid(IllegalArgumentException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler({BusinessConflictException.class, InsufficientFundsException.class,
            ReviewService.AlreadyReviewedException.class})
    ProblemDetail conflict(RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }
}
