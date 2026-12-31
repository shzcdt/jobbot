package io.github.shzcdt.jobbot;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ApplicationModulesTest {

    @Test
    void modulesAreAcyclicAndOnlyUseDeclaredInterfaces() {
        ApplicationModules.of(JobBotApplication.class).verify();
    }
}
