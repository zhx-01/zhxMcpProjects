package com.example.ticket;

import java.security.Principal;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class Confirmation {
    private final TicketStore store;
    public Confirmation(TicketStore store) { this.store = store; }
    public record Choice(boolean confirmed) {}

    // 独立的业务接口，不注册为模型工具。
    @PostMapping("/drafts/{id}/confirm")
    public ResponseEntity<TicketStore.Ticket> confirm(@PathVariable UUID id,
            @RequestBody Choice choice, Principal principal) {
        if (!choice.confirmed()) return ResponseEntity.badRequest().build();
        return ResponseEntity.ofNullable(store.confirm(principal.getName().split("-", 2)[1], id));
    }
}
