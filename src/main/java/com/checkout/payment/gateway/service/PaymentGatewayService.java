package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.exception.EventProcessingException;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.checkout.payment.gateway.model.PostPaymentResponse;
import com.checkout.payment.gateway.model.bank.BankPaymentRequest;
import com.checkout.payment.gateway.model.bank.BankPaymentResponse;
import com.checkout.payment.gateway.repository.PaymentsRepository;
import java.time.YearMonth;
import java.util.UUID;
import com.checkout.payment.gateway.service.client.BankSimulatorClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PaymentGatewayService {

  private static final Logger LOG = LoggerFactory.getLogger(PaymentGatewayService.class);

  private final PaymentsRepository paymentsRepository;
  private final BankSimulatorClient bankSimulatorClient;

    public PaymentGatewayService(PaymentsRepository paymentsRepository,
      BankSimulatorClient bankSimulatorClient) {
    this.paymentsRepository = paymentsRepository;
    this.bankSimulatorClient = bankSimulatorClient;
  }

  public PostPaymentResponse getPaymentById(UUID id) {
    LOG.debug("Requesting payment with ID {}", id);
    return paymentsRepository.get(id)
        .orElseThrow(() -> new EventProcessingException("Payment not found"));
  }

  public PostPaymentResponse processPayment(PostPaymentRequest request) {

    // Step 1: Validate expiry month+year combination (cross-field, can't use @Valid alone)
    validateExpiryDate(request.getExpiryMonth(), request.getExpiryYear());

    // Step 2: Build the request for the bank simulator
    // Simulator expects expiry_date in "MM/yyyy" format e.g. "03/2030"
    String expiryDate = String.format("%02d/%d",
        request.getExpiryMonth(), request.getExpiryYear());

    BankPaymentRequest bankRequest = new BankPaymentRequest(
        request.getCardNumber(),
        expiryDate,
        request.getCurrency(),
        request.getAmount(),
        request.getCvv()
    );

    // Step 3: Call the bank simulator
    BankPaymentResponse bankResponse = bankSimulatorClient.processPayment(bankRequest);

    // Step 4: Map bank response to our payment response
    // Only store last 4 digits of card — compliance requirement
    String cardNumber = request.getCardNumber();
    int lastFourDigits = Integer.parseInt(cardNumber.substring(cardNumber.length() - 4));

    PostPaymentResponse response = new PostPaymentResponse();
    response.setId(UUID.randomUUID());
    response.setStatus(bankResponse.authorized()
        ? PaymentStatus.AUTHORIZED
        : PaymentStatus.DECLINED);
    response.setCardNumberLastFour(lastFourDigits);
    response.setExpiryMonth(request.getExpiryMonth());
    response.setExpiryYear(request.getExpiryYear());
    response.setCurrency(request.getCurrency());
    response.setAmount(request.getAmount());

    // Step 5: Persist in memory and return
    paymentsRepository.add(response);

    LOG.debug("Payment {} processed with status {}", response.getId(), response.getStatus());
    return response;
  }

  private void validateExpiryDate(int month, int year) {
    YearMonth expiry = YearMonth.of(year, month);
    if (expiry.isBefore(YearMonth.now())) {
      throw new IllegalArgumentException(
          "Card expiry date must be in the future");
    }
  }
}


