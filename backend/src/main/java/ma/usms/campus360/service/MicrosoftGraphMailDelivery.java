package ma.usms.campus360.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
@ConditionalOnProperty(prefix = "campus360.mail", name = "transport", havingValue = "graph")
public class MicrosoftGraphMailDelivery implements OutboundMailDelivery {
    private static final String GRAPH_SCOPE = "https://graph.microsoft.com/.default";
    private static final String GRAPH_SEND_MAIL_URL =
            "https://graph.microsoft.com/v1.0/users/{sender}/sendMail";

    private final RestClient restClient;
    private final String tenantId;
    private final String clientId;
    private final String clientSecret;
    private final String senderMailbox;
    private final Object tokenLock = new Object();
    private volatile CachedToken cachedToken;

    public MicrosoftGraphMailDelivery(
            RestClient.Builder restClientBuilder,
            @Value("${campus360.mail.graph.tenant-id:}") String tenantId,
            @Value("${campus360.mail.graph.client-id:}") String clientId,
            @Value("${campus360.mail.graph.client-secret:}") String clientSecret,
            @Value("${campus360.mail.graph.sender:}") String senderMailbox) {
        if (tenantId.isBlank() || clientId.isBlank() || clientSecret.isBlank() || senderMailbox.isBlank()) {
            throw new IllegalStateException(
                    "Graph mail transport requires GRAPH_TENANT_ID, GRAPH_CLIENT_ID, GRAPH_CLIENT_SECRET, and GRAPH_SENDER.");
        }
        this.restClient = restClientBuilder.build();
        this.tenantId = tenantId;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.senderMailbox = senderMailbox;
    }

    @Override
    public void send(String recipient, String subject, String body) {
        var message = Map.of(
                "message", Map.of(
                        "subject", subject,
                        "body", Map.of("contentType", "Text", "content", body),
                        "toRecipients", List.of(Map.of(
                                "emailAddress", Map.of("address", recipient)))),
                "saveToSentItems", false);

        restClient.post()
                .uri(GRAPH_SEND_MAIL_URL, senderMailbox)
                .headers(headers -> headers.setBearerAuth(accessToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .body(message)
                .retrieve()
                .toBodilessEntity();
    }

    private String accessToken() {
        var token = cachedToken;
        if (token != null && token.expiresAt().isAfter(Instant.now().plusSeconds(60))) {
            return token.value();
        }

        synchronized (tokenLock) {
            token = cachedToken;
            if (token != null && token.expiresAt().isAfter(Instant.now().plusSeconds(60))) {
                return token.value();
            }

            var form = new LinkedMultiValueMap<String, String>();
            form.add("client_id", clientId);
            form.add("client_secret", clientSecret);
            form.add("scope", GRAPH_SCOPE);
            form.add("grant_type", "client_credentials");

            var response = restClient.post()
                    .uri("https://login.microsoftonline.com/{tenantId}/oauth2/v2.0/token", tenantId)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(AccessTokenResponse.class);

            if (response == null || response.accessToken() == null || response.accessToken().isBlank()
                    || response.expiresIn() <= 60) {
                throw new IllegalStateException("Microsoft identity returned an invalid Graph access token.");
            }
            token = new CachedToken(response.accessToken(), Instant.now().plusSeconds(response.expiresIn()));
            cachedToken = token;
            return token.value();
        }
    }

    private record AccessTokenResponse(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("expires_in") long expiresIn) {
    }

    private record CachedToken(String value, Instant expiresAt) {
    }
}
