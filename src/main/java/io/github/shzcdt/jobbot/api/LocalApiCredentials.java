package io.github.shzcdt.jobbot.api;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("jobbot.api")
record LocalApiCredentials(List<Account> accounts) {

    record Account(long subject, Role role, String token) {
    }

    enum Role {
        MEMBER, OPERATOR
    }
}
