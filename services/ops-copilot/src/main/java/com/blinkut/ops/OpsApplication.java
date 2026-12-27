package com.blinkut.ops;

import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
@EnableConfigurationProperties(OpsProperties.class)
public class OpsApplication {
    public static void main(String[] args) {
        SpringApplication.run(OpsApplication.class, args);
    }

    /** One definition of the tools, served over MCP and offered to the model. */
    @Bean
    ToolCallbackProvider opsToolCallbacks(OpsTools tools) {
        return MethodToolCallbackProvider.builder().toolObjects(tools).build();
    }
}
