package com.example.ticket;

import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TicketStoreTest {
    @Autowired TicketStore store;
    private TicketStore.Draft draft() {
        return store.prepare("alice", "报销系统", "2026-12-29 09:30", "重新登录后仍报 SSO-401");
    }

    @Test void isolateUsers() {
        assertNull(store.find("alice", "IT-1002"));
        assertNotNull(store.find("bob", "IT-1002"));
        assertNull(store.confirm("bob", draft().draftId()));
    }

    @Test void draftDoesNotSubmit() {
        var before = store.recent("alice");
        draft();
        assertEquals(before, store.recent("alice"));
        assertThrows(IllegalArgumentException.class, () -> store.prepare("alice","报销系统","","未知"));
        assertThrows(IllegalArgumentException.class, () -> store.prepare("alice","报销系统","2026-02-30 10:00","异常"));
    }

    @Test void concurrentConfirmationsCreateOneTicket() throws Exception {
        var draft = draft();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var calls = IntStream.range(0, 6)
                .mapToObj(i -> pool.submit(() -> store.confirm("alice", draft.draftId()))).toList();
            for (var call : calls) assertEquals("IT-1003", call.get().ticketNo());
        }
        assertEquals(2, store.recent("alice").size());
        assertEquals("待受理", store.find("alice","IT-1003").status());
    }
}
