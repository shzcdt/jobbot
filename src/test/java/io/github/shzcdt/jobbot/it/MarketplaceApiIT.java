package io.github.shzcdt.jobbot.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@AutoConfigureMockMvc
@SpringBootTest(properties = {
        "telegrambots.enabled=false",
        "bot.token=",
        "jobbot.orders.timeout-enabled=false",
        "jobbot.api.accounts[0].subject=1401",
        "jobbot.api.accounts[0].role=MEMBER",
        "jobbot.api.accounts[0].token=" + MarketplaceApiIT.CUSTOMER,
        "jobbot.api.accounts[1].subject=1402",
        "jobbot.api.accounts[1].role=MEMBER",
        "jobbot.api.accounts[1].token=" + MarketplaceApiIT.EXECUTOR,
        "jobbot.api.accounts[2].subject=1403",
        "jobbot.api.accounts[2].role=OPERATOR",
        "jobbot.api.accounts[2].token=" + MarketplaceApiIT.OPERATOR
})
class MarketplaceApiIT {

    static final String CUSTOMER = "fixture-customer-demo-credential-00000000";
    static final String EXECUTOR = "fixture-executor-demo-credential-00000000";
    static final String OPERATOR = "fixture-operator-demo-credential-00000000";

    private static final String DRAFT = """
            {"title":"Physics report","description":"Prepare a short report on Newton's laws","price":25}
            """;
    private static final String ORDERS = "/api/v1/orders";
    private static final String WALLET = "/api/v1/wallet";
    private static final String TOP_UP = "/api/v1/ops/wallets/1401/top-ups";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void fullDealEnforcesBothRolesAndParticipantAccessAndIsIdempotent() throws Exception {
        mvc.perform(get(WALLET)).andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mvc.perform(get(WALLET).header(HttpHeaders.AUTHORIZATION, bearer("invalid")))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(WALLET).header(HttpHeaders.AUTHORIZATION, bearer(OPERATOR)))
                .andExpect(status().isForbidden());

        UUID draftKey = UUID.randomUUID();
        request(ORDERS, CUSTOMER, draftKey, "{\"title\":\"x\",\"price\":-1}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors").isArray());
        var created = request(ORDERS, CUSTOMER, draftKey, DRAFT)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn();
        long id = mapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();
        String url = ORDERS + "/" + id;
        assertThat(created.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo(url);
        request(ORDERS, CUSTOMER, draftKey, DRAFT).andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value((int) id));
        request(ORDERS, CUSTOMER, draftKey, DRAFT.replace("25", "26")).andExpect(status().isConflict());

        mvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, bearer(EXECUTOR)))
                .andExpect(status().isNotFound());
        action(url, "PUBLISH", EXECUTOR).andExpect(status().isForbidden());
        action(url, "PUBLISH", CUSTOMER).andExpect(status().isConflict());

        UUID topUpKey = UUID.randomUUID();
        request(TOP_UP, CUSTOMER, topUpKey, "{\"amount\":50}").andExpect(status().isForbidden());
        var credited = request(TOP_UP, OPERATOR, topUpKey, "{\"amount\":50}").andExpect(status().isOk())
                .andReturn();
        var retried = request(TOP_UP, OPERATOR, topUpKey, "{\"amount\":50}").andExpect(status().isOk())
                .andReturn();
        assertThat(retried.getResponse().getContentAsString()).isEqualTo(credited.getResponse().getContentAsString());

        action(url, "PUBLISH", CUSTOMER).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PUBLISHED"));
        mvc.perform(get(ORDERS).param("size", "1").header(HttpHeaders.AUTHORIZATION, bearer(EXECUTOR)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value((int) id))
                .andExpect(jsonPath("$.hasNext").value(false));
        action(url, "CAPTURE", CUSTOMER).andExpect(status().isForbidden());
        action(url, "CAPTURE", EXECUTOR).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ASSIGNED"));
        action(url, "START", EXECUTOR).andExpect(status().isOk());
        action(url, "DELIVER", EXECUTOR).andExpect(status().isOk());
        action(url, "APPROVE", EXECUTOR).andExpect(status().isForbidden());
        action(url, "APPROVE", CUSTOMER).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        action(url, "APPROVE", CUSTOMER).andExpect(status().isOk());

        mvc.perform(get(WALLET).header(HttpHeaders.AUTHORIZATION, bearer(EXECUTOR)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(25));
        request(url + "/reviews", CUSTOMER, UUID.randomUUID(), "{\"rating\":5}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.rating").value(5));
        request(url + "/reviews", CUSTOMER, UUID.randomUUID(), "{\"rating\":4}")
                .andExpect(status().isConflict());
    }

    @Test
    void apiDocumentsBearerSchemeAndRejectsBlockedMembersAndInvalidPage() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.localBearer.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/api/v1/orders']").exists());
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
        mvc.perform(get(ORDERS).param("size", "101").header(HttpHeaders.AUTHORIZATION, bearer(CUSTOMER)))
                .andExpect(status().isBadRequest());

        mvc.perform(get(WALLET).header(HttpHeaders.AUTHORIZATION, bearer(EXECUTOR))).andExpect(status().isOk());
        jdbc.update("UPDATE users SET is_blocked = true WHERE telegram_id = 1402");
        try {
            mvc.perform(get(WALLET).header(HttpHeaders.AUTHORIZATION, bearer(EXECUTOR)))
                    .andExpect(status().isForbidden());
        } finally {
            jdbc.update("UPDATE users SET is_blocked = false WHERE telegram_id = 1402");
        }
    }

    private ResultActions action(String order, String action, String token) throws Exception {
        return mvc.perform(post(order + "/actions/" + action).header(HttpHeaders.AUTHORIZATION, bearer(token)));
    }

    private ResultActions request(String url, String token, UUID key, String body) throws Exception {
        return mvc.perform(post(url).header(HttpHeaders.AUTHORIZATION, bearer(token))
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
