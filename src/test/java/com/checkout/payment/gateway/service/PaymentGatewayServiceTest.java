package com.checkout.payment.gateway.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.exception.EventProcessingException;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.checkout.payment.gateway.model.PostPaymentResponse;
import com.checkout.payment.gateway.model.bank.BankPaymentResponse;
import com.checkout.payment.gateway.repository.PaymentsRepository;
import com.checkout.payment.gateway.service.client.BankSimulatorClient;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PaymentGatewayServiceTest {

  @Mock
  private BankSimulatorClient bankSimulatorClient;

  @Mock
  private PaymentsRepository paymentsRepository;

  @InjectMocks
  private PaymentGatewayService paymentGatewayService;

  private PostPaymentRequest validRequest;

  @BeforeEach
  void setUp() {
    validRequest = new PostPaymentRequest();
    validRequest.setCardNumber("2222405343248877");  // ends in 7 → authorized
    validRequest.setExpiryMonth(3);
    validRequest.setExpiryYear(2030);
    validRequest.setCurrency("GBP");
    validRequest.setAmount(1050);
    validRequest.setCvv("123");
  }

  @Test
  @DisplayName("Should return Authorized when bank authorizes payment")
  void processPayment_authorized() {
    when(bankSimulatorClient.processPayment(any()))
        .thenReturn(new BankPaymentResponse(true, "auth-code-123"));

    PostPaymentResponse response = paymentGatewayService.processPayment(validRequest);

    assertThat(response.getStatus()).isEqualTo(PaymentStatus.AUTHORIZED);
    assertThat(response.getId()).isNotNull();
    assertThat(response.getCurrency()).isEqualTo("GBP");
    assertThat(response.getAmount()).isEqualTo(1050);
    verify(paymentsRepository).add(response);
  }

  @Test
  @DisplayName("Should return Declined when bank declines payment")
  void processPayment_declined() {
    validRequest.setCardNumber("2222405343248878");  // ends in 8 → declined
    when(bankSimulatorClient.processPayment(any()))
        .thenReturn(new BankPaymentResponse(false, null));

    PostPaymentResponse response = paymentGatewayService.processPayment(validRequest);

    assertThat(response.getStatus()).isEqualTo(PaymentStatus.DECLINED);
    verify(paymentsRepository).add(response);
  }

  @Test
  @DisplayName("Should store only last 4 digits of card number")
  void processPayment_masksCardNumberCorrectly() {
    when(bankSimulatorClient.processPayment(any()))
        .thenReturn(new BankPaymentResponse(true, "auth-code"));

    PostPaymentResponse response = paymentGatewayService.processPayment(validRequest);

    assertThat(response.getCardNumberLastFour()).isEqualTo(8877);
  }

  @Test
  @DisplayName("Should throw IllegalArgumentException for expired card — bank never called")
  void processPayment_expiredCard_throwsBeforeBankCall() {
    validRequest.setExpiryMonth(1);
    validRequest.setExpiryYear(2020);  // past date

    assertThatThrownBy(() -> paymentGatewayService.processPayment(validRequest))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("expiry date must be in the future");

    // Bank should never be called for an expired card
    verifyNoInteractions(bankSimulatorClient);
    verifyNoInteractions(paymentsRepository);
  }

  @Test
  @DisplayName("Should propagate exception when bank is unavailable — nothing saved")
  void processPayment_bankUnavailable_nothingSaved() {
    when(bankSimulatorClient.processPayment(any()))
        .thenThrow(new EventProcessingException("Bank unavailable"));

    assertThatThrownBy(() -> paymentGatewayService.processPayment(validRequest))
        .isInstanceOf(EventProcessingException.class);

    // Payment must not be saved if bank call failed
    verifyNoInteractions(paymentsRepository);
  }

  @Test
  @DisplayName("Should retrieve existing payment by ID")
  void getPaymentById_found() {
    UUID id = UUID.randomUUID();
    PostPaymentResponse stored = new PostPaymentResponse();
    stored.setId(id);
    stored.setStatus(PaymentStatus.AUTHORIZED);

    when(paymentsRepository.get(id)).thenReturn(Optional.of(stored));

    PostPaymentResponse result = paymentGatewayService.getPaymentById(id);

    assertThat(result).isEqualTo(stored);
  }

  @Test
  @DisplayName("Should throw EventProcessingException for unknown payment ID")
  void getPaymentById_notFound() {
    UUID unknownId = UUID.randomUUID();
    when(paymentsRepository.get(unknownId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> paymentGatewayService.getPaymentById(unknownId))
        .isInstanceOf(EventProcessingException.class);
  }
}
