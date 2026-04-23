package com.checkout.payment.gateway.controller;


import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.model.PostPaymentResponse;
import com.checkout.payment.gateway.model.bank.BankPaymentResponse;
import com.checkout.payment.gateway.repository.PaymentsRepository;
import java.util.UUID;
import com.checkout.payment.gateway.service.client.BankSimulatorClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentGatewayControllerTest {

  @Autowired
  private MockMvc mvc;
  @Autowired
  PaymentsRepository paymentsRepository;

  @MockBean
  private BankSimulatorClient bankSimulatorClient;

  @Test
  void whenPaymentWithIdExistThenCorrectPaymentIsReturned() throws Exception {
    PostPaymentResponse payment = new PostPaymentResponse();
    payment.setId(UUID.randomUUID());
    payment.setAmount(10);
    payment.setCurrency("USD");
    payment.setStatus(PaymentStatus.AUTHORIZED);
    payment.setExpiryMonth(12);
    payment.setExpiryYear(2024);
    payment.setCardNumberLastFour(4321);

    paymentsRepository.add(payment);

    mvc.perform(MockMvcRequestBuilders.get("/api/payments/" + payment.getId()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value(payment.getStatus().getName()))
        .andExpect(jsonPath("$.cardNumberLastFour").value(payment.getCardNumberLastFour()))
        .andExpect(jsonPath("$.expiryMonth").value(payment.getExpiryMonth()))
        .andExpect(jsonPath("$.expiryYear").value(payment.getExpiryYear()))
        .andExpect(jsonPath("$.currency").value(payment.getCurrency()))
        .andExpect(jsonPath("$.amount").value(payment.getAmount()));
  }

  @Test
  void whenPaymentWithIdDoesNotExistThen404IsReturned() throws Exception {
    mvc.perform(MockMvcRequestBuilders.get("/api/payments/" + UUID.randomUUID()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.message").value("Page not found"));
  }


  @Test
  @DisplayName("POST valid payment, card ends in odd → 200 Authorized")
  void whenValidPaymentSubmittedThenAuthorizedResponseReturned() throws Exception {
    // Records use constructor — no setters
    when(bankSimulatorClient.processPayment(any()))
        .thenReturn(new BankPaymentResponse(true, "auth-code-123"));

    String body = """
                {
                  "cardNumber": "2222405343248877",
                  "expiryMonth": 3,
                  "expiryYear": 2030,
                  "currency": "GBP",
                  "amount": 1050,
                  "cvv": "123"
                }
                """;

    mvc.perform(post("/api/payments")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("Authorized"))
        .andExpect(jsonPath("$.cardNumberLastFour").value(8877))
        .andExpect(jsonPath("$.currency").value("GBP"))
        .andExpect(jsonPath("$.amount").value(1050))
        .andExpect(jsonPath("$.id").isNotEmpty());
  }

  @Test
  @DisplayName("POST valid payment, card ends in even → 200 Declined")
  void whenValidPaymentSubmittedWithEvenCardThenDeclinedResponseReturned() throws Exception {
    when(bankSimulatorClient.processPayment(any()))
        .thenReturn(new BankPaymentResponse(false, null));

    String body = """
                {
                  "cardNumber": "2222405343248878",
                  "expiryMonth": 3,
                  "expiryYear": 2030,
                  "currency": "GBP",
                  "amount": 1050,
                  "cvv": "123"
                }
                """;

    mvc.perform(post("/api/payments")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("Declined"))
        .andExpect(jsonPath("$.cardNumberLastFour").value(8878));
  }

  @Test
  @DisplayName("POST with invalid card number → 400 Rejected")
  void whenCardNumberTooShortThen400Returned() throws Exception {
    String body = """
                {
                  "cardNumber": "1234",
                  "expiryMonth": 3,
                  "expiryYear": 2030,
                  "currency": "GBP",
                  "amount": 1050,
                  "cvv": "123"
                }
                """;

    mvc.perform(post("/api/payments")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("POST with invalid CVV → 400 Rejected")
  void whenCvvIsInvalidThen400Returned() throws Exception {
    String body = """
                {
                  "cardNumber": "2222405343248877",
                  "expiryMonth": 3,
                  "expiryYear": 2030,
                  "currency": "GBP",
                  "amount": 1050,
                  "cvv": "12"
                }
                """;

    mvc.perform(post("/api/payments")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("POST with unsupported currency → 400 Rejected")
  void whenCurrencyIsInvalidThen400Returned() throws Exception {
    String body = """
                {
                  "cardNumber": "2222405343248877",
                  "expiryMonth": 3,
                  "expiryYear": 2030,
                  "currency": "JPY",
                  "amount": 1050,
                  "cvv": "123"
                }
                """;

    mvc.perform(post("/api/payments")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("POST with expired card → 400 Rejected")
  void whenCardIsExpiredThen400Returned() throws Exception {
    String body = """
                {
                  "cardNumber": "2222405343248877",
                  "expiryMonth": 1,
                  "expiryYear": 2020,
                  "currency": "GBP",
                  "amount": 1050,
                  "cvv": "123"
                }
                """;

    mvc.perform(post("/api/payments")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("POST with negative amount → 400 Rejected")
  void whenAmountIsNegativeThen400Returned() throws Exception {
    String body = """
                {
                  "cardNumber": "2222405343248877",
                  "expiryMonth": 3,
                  "expiryYear": 2030,
                  "currency": "GBP",
                  "amount": -100,
                  "cvv": "123"
                }
                """;

    mvc.perform(post("/api/payments")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body))
        .andExpect(status().isBadRequest());
  }

}
