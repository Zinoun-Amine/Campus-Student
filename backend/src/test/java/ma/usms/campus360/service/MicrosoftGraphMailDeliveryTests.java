package ma.usms.campus360.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class MicrosoftGraphMailDeliveryTests {
    @Test
    void getsAndCachesAnAppOnlyTokenBeforeSendingMailThroughGraph() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        var delivery = new MicrosoftGraphMailDelivery(
                builder, "tenant-id", "client-id", "client-secret", "sender@example.com");

        server.expect(requestTo("https://login.microsoftonline.com/tenant-id/oauth2/v2.0/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("grant_type=client_credentials")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("scope=https%3A%2F%2Fgraph.microsoft.com%2F.default")))
                .andRespond(withSuccess(
                        "{\"access_token\":\"test-token\",\"expires_in\":3600,\"token_type\":\"Bearer\"}",
                        MediaType.APPLICATION_JSON));

        for (int i = 0; i < 2; i++) {
            server.expect(requestTo(startsWith("https://graph.microsoft.com/v1.0/users/")))
                    .andExpect(method(HttpMethod.POST))
                    .andExpect(header("Authorization", "Bearer test-token"))
                    .andExpect(jsonPath("$.message.subject").value("Campus360 verification"))
                    .andExpect(jsonPath("$.message.body.content").value("123456"))
                    .andExpect(jsonPath("$.message.toRecipients[0].emailAddress.address").value("student@example.com"))
                    .andRespond(withStatus(HttpStatus.ACCEPTED));
        }
        for (int i = 0; i < 2; i++) {
            delivery.send("student@example.com", "Campus360 verification", "123456");
        }

        server.verify();
    }

    @Test
    void graphTransportRequiresAllCredentialsAtStartup() {
        var exception = org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> new MicrosoftGraphMailDelivery(
                        RestClient.builder(), "", "client-id", "client-secret", "sender@example.com"));

        org.junit.jupiter.api.Assertions.assertTrue(exception.getMessage().contains("GRAPH_TENANT_ID"));
    }
}
