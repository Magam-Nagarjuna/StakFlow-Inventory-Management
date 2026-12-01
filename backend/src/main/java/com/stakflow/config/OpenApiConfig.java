package com.stakflow.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI stakFlowOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("StakFlow Inventory & Stock Management API")
                        .version("v1")
                        .description("REST APIs for categories, products, suppliers, purchases, sales, inventory, stock movements, and audit logs.")
                        .contact(new Contact().name("StakFlow Engineering")));
    }
}
