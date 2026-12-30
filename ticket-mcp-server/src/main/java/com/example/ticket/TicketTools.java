package com.example.ticket;

import java.util.List;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema.*;
import org.springframework.ai.mcp.annotation.*;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class TicketTools {
    private final TicketStore store;
    private final JsonMapper json;
    public TicketTools(TicketStore store, JsonMapper json) { this.store = store; this.json = json; }

    private String caller(McpSyncServerExchange exchange) {
        return (String) exchange.transportContext().get("caller");
    }

    private String employee(McpSyncServerExchange exchange) {
        return caller(exchange).split("-", 2)[1];
    }

    // 显式返回 JSON 文本，便于命令行、Java 客户端和模型读取同一份业务数据。
    private CallToolResult result(Object value) {
        return CallToolResult.builder().addTextContent(json.writeValueAsString(value)).isError(false).build();
    }

    private CallToolResult error(String message) {
        return CallToolResult.builder().addTextContent(message).isError(true).build();
    }

    @McpTool(name = "find_my_ticket", description = "按编号查询本人正式工单的状态和处理组",
        annotations = @McpTool.McpAnnotations(readOnlyHint = true, idempotentHint = true,
            destructiveHint = false, openWorldHint = false))
    public CallToolResult find(McpSyncServerExchange exchange,
            @McpToolParam(description = "工单号，例如 IT-1001", required = true) String ticketNo) {
        var ticket = store.find(employee(exchange), ticketNo);
        // 查无此单和无权查看使用同一提示，避免泄露他人的工单是否存在。
        return ticket == null ? error("未找到你有权查看的工单") : result(ticket);
    }

    @McpTool(name = "list_my_tickets", description = "按新到旧查询本人最近五张正式工单",
        annotations = @McpTool.McpAnnotations(readOnlyHint = true, idempotentHint = true,
            destructiveHint = false, openWorldHint = false))
    public CallToolResult list(McpSyncServerExchange exchange) {
        return result(store.recent(employee(exchange)));
    }

    @McpTool(name = "prepare_ticket", description = "仅准备工单草稿，必须由员工在页面确认提交",
        annotations = @McpTool.McpAnnotations(destructiveHint = false, openWorldHint = false))
    public CallToolResult prepare(McpSyncServerExchange exchange,
            @McpToolParam(description = "故障系统", required = true) String system,
            @McpToolParam(description = "发生时间 yyyy-MM-dd HH:mm", required = true) String occurredAt,
            @McpToolParam(description = "故障现象，保留原始错误码", required = true) String description) {
        if (!caller(exchange).startsWith("desk-")) return error("请到 IT 服务台申请建单");
        try {
            return result(store.prepare(employee(exchange), system, occurredAt, description));
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        }
    }

    @McpResource(uri = "itdesk://sso/guide", name = "SSO 提单指南", mimeType = "text/plain")
    public ReadResourceResult guide() {
        var text = "重新登录后仍报 SSO-401，请提供系统、发生时间和故障现象。请勿附上密码或验证码。";
        return new ReadResourceResult(List.of(
            new TextResourceContents("itdesk://sso/guide", "text/plain", text)));
    }

    @McpPrompt(name = "ticket_summary", description = "整理报障信息")
    public GetPromptResult summary(@McpArg(name = "issue", required = true) String issue) {
        var text = "从下列报障中提取系统、时间和现象，缺失项请追问。\n" + issue;
        return new GetPromptResult("工单摘要", List.of(new PromptMessage(Role.USER, new TextContent(text))));
    }
}
