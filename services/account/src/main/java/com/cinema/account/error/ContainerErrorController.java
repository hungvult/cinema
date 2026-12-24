package com.cinema.account.error;

import jakarta.servlet.RequestDispatcher;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Formats errors raised outside Spring MVC, such as a URL refused by the HTTP firewall. */
@RestController
class ContainerErrorController implements ErrorController {

  @RequestMapping("/error")
  ResponseEntity<ApiError> error(
      @RequestAttribute(RequestDispatcher.ERROR_STATUS_CODE) int statusCode) {
    HttpStatus status = HttpStatus.resolve(statusCode);
    if (status == null) {
      status = HttpStatus.INTERNAL_SERVER_ERROR;
    }
    return ResponseEntity.status(status)
        .contentType(MediaType.APPLICATION_JSON)
        .body(ApiError.of(status));
  }
}
