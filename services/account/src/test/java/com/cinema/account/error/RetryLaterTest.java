package com.cinema.account.error;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class RetryLaterTest {

  @RestController
  static class BusyController {

    @GetMapping("/busy")
    void busy() {
      throw new RetryLaterException(ErrorCode.SERVICE_BUSY, Duration.ofMillis(1500));
    }
  }

  @Test
  void answers503WithRetryAfterRoundedUp() throws Exception {
    MockMvcBuilders.standaloneSetup(new BusyController())
        .setControllerAdvice(new ApiExceptionHandler())
        .build()
        .perform(get("/busy"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(header().string("Retry-After", "2"))
        .andExpect(jsonPath("$.code").value("SERVICE_BUSY"))
        .andExpect(jsonPath("$.errors").isEmpty());
  }
}
