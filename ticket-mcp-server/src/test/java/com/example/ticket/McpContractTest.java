package com.example.ticket;

import java.net.http.*;
import java.net.URI;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import io.modelcontextprotocol.client.*;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class McpContractTest {
    @LocalServerPort int port;

    private McpSyncClient login(String account) {
        var transport = HttpClientStreamableHttpTransport.builder("http://127.0.0.1:" + port)
            .endpoint("/mcp")
            .httpRequestCustomizer((request, method, uri, body, context) ->
                request.setHeader("Authorization", "Basic " +
                    HttpHeaders.encodeBasicAuth(account,"local-" + account,null))).build();
        var client = McpClient.sync(transport).build();
        client.initialize();
        return client;
    }

    @Test void discoverAndRead() {
        try (var client = login("desk-alice")) {
            var tools = client.listTools().tools();
            assertEquals(3, tools.size());
            var find = tools.stream().filter(t -> t.name().equals("find_my_ticket")).findFirst().orElseThrow();
            assertEquals(List.of("ticketNo"), find.inputSchema().get("required"));
            assertTrue(find.annotations().readOnlyHint());
            assertFalse(find.annotations().destructiveHint());
            var result = client.callTool(new CallToolRequest("find_my_ticket", Map.of("ticketNo","IT-1001")));
            assertFalse(result.isError());
            assertTrue(((TextContent) result.content().getFirst()).text().contains("网络组"));
            assertTrue(client.callTool(new CallToolRequest("find_my_ticket", Map.of("ticketNo","IT-1002"))).isError());
            assertEquals("itdesk://sso/guide", client.listResources().resources().getFirst().uri());
            assertEquals("ticket_summary", client.listPrompts().prompts().getFirst().name());
        }
    }

    @Test void inspectorReadsGuideAndRendersPrompt() {
        try (var client = login("desk-alice")) {
            // 读取资源正文，验证页面拿到的是指南内容而非仅有名称。
            var guide = client.readResource(new ReadResourceRequest("itdesk://sso/guide"));
            assertTrue(((TextResourceContents) guide.contents().getFirst()).text().contains("请勿附上密码"));
            // 验证模板保留用户参数，不调用大模型。
            var prompt = client.getPrompt(new GetPromptRequest("ticket_summary", Map.of("issue", "SSO-401")));
            var content = (TextContent) prompt.messages().getFirst().content();
            assertTrue(content.text().endsWith("SSO-401"));
        }
    }

    @Test void officeCannotWriteEvenByCallingTheToolDirectly() {
        try (var client = login("office-alice")) {
            var result = client.callTool(new CallToolRequest("prepare_ticket", Map.of(
                "system","报销系统","occurredAt","2026-12-29 09:30","description","SSO-401")));
            assertTrue(result.isError());
            assertTrue(((TextContent)result.content().getFirst()).text().contains("IT 服务台"));
        }
    }

    @Test void protectEndpoints() throws Exception {
        try (var http = HttpClient.newHttpClient()) {
            String base = "http://127.0.0.1:" + port;
            var anonymous = HttpRequest.newBuilder(URI.create(base + "/mcp")).GET().build();
            assertEquals(401, http.send(anonymous,HttpResponse.BodyHandlers.discarding()).statusCode());
            var office = HttpRequest.newBuilder(URI.create(base + "/drafts/"+UUID.randomUUID()+"/confirm"))
                .header("Authorization","Basic " + HttpHeaders.encodeBasicAuth("office-alice","local-office-alice",null))
                .POST(HttpRequest.BodyPublishers.ofString("{}")).build();
            assertEquals(403, http.send(office,HttpResponse.BodyHandlers.discarding()).statusCode());
        }
    }
}
