package com.example.desk;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;
import io.modelcontextprotocol.client.*;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.*;
import org.springframework.ai.mcp.*;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

@Component
public class TicketConnection {
    private final String url;
    private final String app;
    private final RestClient rest;

    public TicketConnection(@Value("${desk.url}") String url, @Value("${desk.app}") String app) {
        this.url = url;
        this.app = app;
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(6));
        rest = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    boolean canDraft() { return "desk".equals(app); }

    private String authorization(String employee) {
        // 仅演示。employee 来自 Spring Security，绝不从聊天内容中提取。
        String login = app + "-" + employee;
        return "Basic " + HttpHeaders.encodeBasicAuth(login, "local-" + login, null);
    }

    public McpSyncClient connect(String employee) {
        var transport = HttpClientStreamableHttpTransport.builder(url)
            .endpoint("/mcp").connectTimeout(Duration.ofSeconds(3))
            .httpRequestCustomizer((request, method, uri, body, context) ->
                request.setHeader("Authorization", authorization(employee)))
            .build();
        var client = McpClient.sync(transport)
            .initializationTimeout(Duration.ofSeconds(6))
            .requestTimeout(Duration.ofSeconds(8)).build();
        try {
            client.initialize(); // 协商协议版本和能力，SDK 随后发送 initialized 通知。
            return client;
        } catch (RuntimeException ex) {
            client.close();
            throw ex;
        }
    }

    boolean allowed(String name) {
        return switch (name) {
            case "find_my_ticket", "list_my_tickets" -> true;
            case "prepare_ticket" -> canDraft();
            default -> false;
        };
    }

    public ToolCallback[] callbacks(McpSyncClient client) {
        return SyncMcpToolCallbackProvider.builder()
            .mcpClients(client)
            .toolFilter((connection, tool) -> allowed(tool.name()))
            // 本例只有一个服务端，保持模型工具名与远端名称一致。
            .toolNamePrefixGenerator(McpToolNamePrefixGenerator.noPrefix())
            .build().getToolCallbacks();
    }

    public JsonNode confirm(String employee, UUID id) {
        if (!canDraft()) throw new IllegalStateException("办公助手只读");
        return rest.post().uri("/drafts/{id}/confirm", id)
            .header("Authorization", authorization(employee))
            .body(Map.of("confirmed", true)).retrieve().body(JsonNode.class);
    }
}
