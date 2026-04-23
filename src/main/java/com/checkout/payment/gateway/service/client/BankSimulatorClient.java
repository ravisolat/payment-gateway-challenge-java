package com.checkout.payment.gateway.service.client;


import com.checkout.payment.gateway.exception.EventProcessingException;
import com.checkout.payment.gateway.model.bank.BankPaymentRequest;
import com.checkout.payment.gateway.model.bank.BankPaymentResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestTemplate;


@Component
public class BankSimulatorClient {

  private static final Logger LOG = LoggerFactory.getLogger(BankSimulatorClient.class);

  private final RestTemplate restTemplate;

  @Value("${bank.simulator.base-url}")
  private String bankSimulatorBaseUrl;

  public BankSimulatorClient(RestTemplate restTemplate) {
    this.restTemplate = restTemplate;
  }

  public BankPaymentResponse processPayment(BankPaymentRequest request) {
    try {
      LOG.debug("Sending payment to bank simulator, card ending: {}",
          request.cardNumber().substring(request.cardNumber().length() - 4));

      return restTemplate.postForObject(
          bankSimulatorBaseUrl + "/payments",
          request,
          BankPaymentResponse.class
      );
    } catch (HttpServerErrorException e) {
      // Simulator returns 503 when card number ends in 0
      LOG.error("Bank simulator returned server error: {}", e.getStatusCode());
      throw new EventProcessingException("Bank unavailable, please try again later");
    }
  }
}