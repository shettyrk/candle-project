package com.glowandwick.payment;

import static org.springframework.http.HttpStatus.*;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import org.springframework.web.server.ResponseStatusException;

@Component
public class Razorpay {
    private final String key, secret, webhook;
    private final RestClient api;

    @org.springframework.beans.factory.annotation.Autowired
    public Razorpay(
            @Value("${RAZORPAY_KEY_ID:}") String key,
            @Value("${RAZORPAY_KEY_SECRET:}") String secret,
            @Value("${RAZORPAY_WEBHOOK_SECRET:}") String webhook) {
        this(key, secret, webhook, clientBuilder());
    }

    Razorpay(String key, String secret, String webhook, RestClient.Builder builder) {
        this.key = key;
        this.secret = secret;
        this.webhook = webhook;
        api = builder.baseUrl("https://api.razorpay.com/v1")
                .defaultHeaders(headers -> headers.setBasicAuth(key, secret))
                .build();
    }

    private static RestClient.Builder clientBuilder() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3500);
        factory.setReadTimeout(8000);
        return RestClient.builder().requestFactory(factory);
    }

    public String key() {
        return key;
    }

    public boolean enabled() {
        return !key.isBlank() && !secret.isBlank() && !webhook.isBlank();
    }

    public void requireEnabled() {
        if (!enabled())
            throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Online payment is currently unavailable");
    }

    public String createOrder(UUID order, long paise) {
        requireEnabled();
        String receipt = order.toString();
        JsonNode response;
        try {
            response = exchange(() -> api.post()
                    .uri("/orders")
                    .body(Map.of("amount", paise, "currency", "INR", "receipt", receipt))
                    .retrieve()
                    .body(JsonNode.class));
        } catch (ResponseStatusException uncertain) {
            // A timeout or duplicate receipt can follow a successfully created remote order.
            JsonNode matches = exchange(() -> api.get()
                            .uri("/orders?receipt={receipt}&count=2", receipt)
                            .retrieve()
                            .body(JsonNode.class))
                    .path("items");
            if (!matches.isArray() || matches.size() != 1) throw uncertain;
            response = matches.get(0);
        }
        if (!receipt.equals(response.path("receipt").asText())
                || !"INR".equals(response.path("currency").asText())
                || response.path("amount").asLong(-1) != paise
                || !response.path("id").asText().matches("order_[a-zA-Z0-9]+"))
            throw new ResponseStatusException(BAD_GATEWAY, "Invalid gateway order");
        return response.get("id").asText();
    }

    public JsonNode payment(String id) {
        return exchange(() -> api.get().uri("/payments/{id}", id).retrieve().body(JsonNode.class));
    }

    public JsonNode refund(String id, UUID refund, long paise) {
        return exchange(() -> api.post()
                .uri("/payments/{id}/refund", id)
                .header("X-Refund-Idempotency", refund.toString())
                .body(Map.of("amount", paise, "receipt", refund.toString()))
                .retrieve()
                .body(JsonNode.class));
    }

    private JsonNode exchange(java.util.function.Supplier<JsonNode> call) {
        requireEnabled();
        try {
            JsonNode result = call.get();
            if (result != null && result.isObject()) return result;
        } catch (RestClientException ignored) {
            /* provider responses may contain private data */
        }
        throw new ResponseStatusException(BAD_GATEWAY, "Payment provider unavailable. Please retry.");
    }

    public void verifyCheckout(String order, String payment, String signature) {
        requireEnabled();
        verify(secret, (order + "|" + payment).getBytes(StandardCharsets.UTF_8), signature);
    }

    public void verifyWebhook(byte[] bytes, String signature) {
        if (webhook.isBlank()) throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Webhooks are unconfigured");
        verify(webhook, bytes, signature);
    }

    static void verify(String secret, byte[] data, String hex) {
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            if (hex == null
                    || !hex.matches("[0-9a-fA-F]{64}")
                    || !MessageDigest.isEqual(hmac.doFinal(data), HexFormat.of().parseHex(hex)))
                throw new ResponseStatusException(BAD_REQUEST, "Invalid payment signature");
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
