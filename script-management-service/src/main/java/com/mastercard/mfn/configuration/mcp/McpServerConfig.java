package com.mastercard.mfn.configuration.mcp;

import com.mastercard.mfn.tools.DbObjectCreationTools;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

//@Configuration
public class McpServerConfig {

   // @Bean
    ToolCallbackProvider mcpToolCallbackProvider(DbObjectCreationTools dbObjectCreationTools) {
        // Configure and return a ToolCallbackProvider for MCP tools
        // This provider will be used by the Spring AI MCP Client to discover and invoke tools
        return MethodToolCallbackProvider.builder()
                .toolObjects(dbObjectCreationTools)
                .build();
    }
}
