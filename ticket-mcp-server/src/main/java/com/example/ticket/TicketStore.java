package com.example.ticket;

import java.time.LocalDateTime;
import java.time.format.*;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TicketStore {
    public record Ticket(String ticketNo, String title, String status, String assignee) {}
    public record Draft(UUID draftId, String system, String occurredAt, String description) {}
    private final JdbcClient db;
    public TicketStore(JdbcClient db) { this.db = db; }

    private static final String SELECT = """
        select 'IT-' || id as ticket_no, title, status, assignee
        from tickets where owner = ?
        """;

    public Ticket find(String owner, String ticketNo) {
        if (ticketNo == null || !ticketNo.matches("IT-[0-9]{4,12}")) return null;
        return db.sql(SELECT + " and id = ?")
            .params(owner, Long.parseLong(ticketNo.substring(3)))
            .query(Ticket.class).optional().orElse(null);
    }

    public List<Ticket> recent(String owner) {
        return db.sql(SELECT + " order by id desc limit 5")
            .param(owner).query(Ticket.class).list();
    }

    public Draft prepare(String owner, String system, String occurredAt, String description) {
        if (system == null || system.isBlank() || system.length() > 40 ||
            description == null || description.isBlank() || description.length() > 300 ||
            occurredAt == null) throw new IllegalArgumentException("请补充系统、发生时间和故障现象");
        try {
            LocalDateTime.parse(occurredAt, DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm")
                .withResolverStyle(ResolverStyle.STRICT));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("请核对时间，格式为 yyyy-MM-dd HH:mm");
        }
        var draft = new Draft(UUID.randomUUID(), system.strip(), occurredAt, description.strip());
        db.sql("insert into drafts(id,owner,app_name,occurred,detail) values(?,?,?,?,?)")
            .params(draft.draftId(), owner, draft.system(), occurredAt, draft.description()).update();
        return draft;
    }

    @Transactional
    public Ticket confirm(String owner, UUID draftId) {
        // 同一草稿的并发请求在这里排队。先校验归属，再检查是否已经提交。
        var draft = db.sql("select * from drafts where id = ? and owner = ? for update")
            .params(draftId, owner).query((rs, i) -> new Draft(draftId, rs.getString("app_name"),
                rs.getString("occurred"), rs.getString("detail"))).optional();
        if (draft.isEmpty()) return null;
        var saved = byDraft(owner, draftId);
        if (saved != null) return saved;

        // 演示分派规则。详情仍保存在关联草稿里。
        var d = draft.get();
        boolean sso = d.description().toUpperCase(Locale.ROOT).contains("SSO");
        String title = d.system() + (sso ? " SSO 登录异常" : " 使用异常");
        db.sql("insert into tickets(owner,title,status,assignee,draft_id) values(?,?,?,?,?)")
            .params(owner, title, "待受理", sso ? "统一认证组" : "一线支持组", draftId).update();
        return byDraft(owner, draftId);
    }

    private Ticket byDraft(String owner, UUID id) {
        return db.sql(SELECT + " and draft_id = ?").params(owner, id)
            .query(Ticket.class).optional().orElse(null);
    }
}
