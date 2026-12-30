package com.invoicescanner.invoice;

import com.invoicescanner.document.InvalidDocumentException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Turns failures into RFC 9457 problem responses. The parent class covers Spring's own exceptions. */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	@ExceptionHandler
	ProblemDetail invalidDocument(InvalidDocumentException ex) {
		return ProblemDetail.forStatusAndDetail(switch (ex.reason()) {
			case EMPTY -> HttpStatus.BAD_REQUEST;
			case UNSUPPORTED_TYPE -> HttpStatus.UNSUPPORTED_MEDIA_TYPE;
			case UNREADABLE -> HttpStatus.UNPROCESSABLE_CONTENT;
		}, ex.getMessage());
	}

	@ExceptionHandler
	ProblemDetail scanFailed(ScanFailedException ex) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(switch (ex.reason()) {
			case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
			case TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
			case INVALID_RESPONSE -> HttpStatus.BAD_GATEWAY;
		}, ex.getMessage());
		problem.setProperty("invoiceId", ex.invoiceId());
		return problem;
	}

	@ExceptionHandler
	ProblemDetail database(DataAccessException ex) {
		log.error("Database access failed", ex);
		return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "The invoice database is unavailable");
	}

}
