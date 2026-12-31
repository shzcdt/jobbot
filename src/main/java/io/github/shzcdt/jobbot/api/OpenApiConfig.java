package io.github.shzcdt.jobbot.api;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@OpenAPIDefinition(info = @Info(title = "JobBot API", version = "v1",
        description = "Marketplace orders, reviews and virtual escrow"),
        security = @SecurityRequirement(name = "localBearer"))
@SecurityScheme(name = "localBearer", type = SecuritySchemeType.HTTP, scheme = "bearer",
        description = "Locally provisioned demo credential for a marketplace member or operator")
class OpenApiConfig {
}
