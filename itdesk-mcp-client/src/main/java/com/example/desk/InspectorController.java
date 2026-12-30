package com.example.desk;

import java.security.Principal;
import java.util.Map;
import java.util.Set;
import io.modelcontextprotocol.spec.McpSchema.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

// 只放在 IT 服务台模块，办公助手没有调试入口或调试接口。
@RestController
@RequestMapping("/api/inspector")
public class InspectorController {
    private static final String GUIDE = "itdesk://sso/guide";
    private static final String SUMMARY = "ticket_summary";
    private final TicketConnection tickets;

    public InspectorController(TicketConnection tickets) {
        this.tickets = tickets;
    }

    // 从已登录的会话获取身份，浏览器不能指定目标服务器、账号或凭证。
    @GetMapping
    public Map<String, Object> catalog(Principal user) {
        try (var client = tickets.connect(user.getName())) {
            // 按实际发现结果展示名称、描述和参数约束，并沿用应用的白名单。
            var tools = client.listTools().tools().stream().filter(t -> tickets.allowed(t.name())).toList();
            var resources = client.listResources().resources().stream().filter(r -> GUIDE.equals(r.uri())).toList();
            var prompts = client.listPrompts().prompts().stream().filter(p -> SUMMARY.equals(p.name())).toList();
            return Map.of("server", client.getServerInfo().name(),
                "tools", tools, "resources", resources, "prompts", prompts);
        }
    }

    public record Request(String method, Params params) {}
    public record Params(String name, String uri, Map<String, Object> arguments) {}

    // 只接受示例支持的三种 MCP 操作，正式提交仍须走独立的人工确认流程。
    @PostMapping
    public Object execute(@RequestBody Request request, Principal user) {
        var p = request.params();
        if (request.method() == null || p == null) throw invalid();
        Map<String, Object> args = p.arguments() == null ? Map.of() : p.arguments();
        try (var client = tickets.connect(user.getName())) {
            return switch (request.method()) {
                case "tools/call" -> {
                    if (p.name() == null || !tickets.allowed(p.name())) throw invalid();
                    // 每个工具都只接受公布的字段，禁止额外传入 owner 或员工身份。
                    switch (p.name()) {
                        case "find_my_ticket" -> check(args, "ticketNo");
                        case "list_my_tickets" -> check(args);
                        case "prepare_ticket" -> check(args, "system", "occurredAt", "description");
                        default -> throw invalid();
                    }
                    yield client.callTool(new CallToolRequest(p.name(), args));
                }
                case "resources/read" -> {
                    if (!GUIDE.equals(p.uri()) || !args.isEmpty()) throw invalid();
                    yield client.readResource(new ReadResourceRequest(GUIDE));
                }
                case "prompts/get" -> {
                    if (!SUMMARY.equals(p.name())) throw invalid();
                    check(args, "issue");
                    yield client.getPrompt(new GetPromptRequest(SUMMARY, args));
                }
                default -> throw invalid();
            };
        }
    }

    private static void check(Map<String, Object> args, String... fields) {
        if (!args.keySet().equals(Set.of(fields))) throw invalid();
        for (var value : args.values()) {
            if (!(value instanceof String text) || text.isBlank() || text.length() > 500) throw invalid();
        }
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
}
