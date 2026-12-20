package com.glowandwick.payment;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

class GatewayOrderTest {
    final UUID receipt = UUID.randomUUID();
    final RestClient.Builder builder = RestClient.builder();
    final MockRestServiceServer remote = MockRestServiceServer.bindTo(builder).build();
    final Razorpay gateway = new Razorpay("unit", "unit-secret", "unit-webhook", builder);

    String response(long paise) {
        return """
          {"entity":"order","receipt":"%s","amount":%d,"currency":"INR","id":"order_abc"}
          """
                .formatted(receipt, paise);
    }

    @Test
    void sendsServerCalculatedPaiseAndRecoversUniqueReceiptAfterGatewayError() {
        remote.expect(requestTo("https://api.razorpay.com/v1/orders"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.amount").value(109900))
                .andExpect(jsonPath("$.receipt").value(receipt.toString()))
                .andRespond(withServerError());
        remote.expect(requestTo("https://api.razorpay.com/v1/orders?receipt=" + receipt + "&count=2"))
                .andRespond(withSuccess("{\"items\":[" + response(109900) + "]}", MediaType.APPLICATION_JSON));
        assertEquals("order_abc", gateway.createOrder(receipt, 109900));
        remote.verify();
    }

    @Test
    void rejectsProviderOrderWithDifferentAmount() {
        remote.expect(requestTo("https://api.razorpay.com/v1/orders"))
                .andRespond(withSuccess(response(100), MediaType.APPLICATION_JSON));
        assertThrows(ResponseStatusException.class, () -> gateway.createOrder(receipt, 109900));
        remote.verify();
    }
}
