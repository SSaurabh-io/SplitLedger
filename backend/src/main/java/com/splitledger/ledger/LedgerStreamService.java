package com.splitledger.ledger;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class LedgerStreamService {

    private final ConcurrentHashMap<Long, CopyOnWriteArrayList<SseEmitter>> channels = new ConcurrentHashMap<>();

    public SseEmitter subscribe(Long groupId) {
        SseEmitter emitter = new SseEmitter(30L * 60L * 1000L);
        channels.computeIfAbsent(groupId, k -> new CopyOnWriteArrayList<>()).add(emitter);

        Runnable cleanup = () -> removeEmitter(groupId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ex -> cleanup.run());

        try {
            emitter.send(SseEmitter.event().name("connected").data("ok"));
        } catch (IOException ex) {
            cleanup.run();
        }
        return emitter;
    }

    public void publish(Long groupId, String eventType) {
        List<SseEmitter> list = channels.get(groupId);
        if (list == null || list.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name("ledger-update").data(eventType));
            } catch (IOException ex) {
                removeEmitter(groupId, emitter);
            }
        }
    }

    private void removeEmitter(Long groupId, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> list = channels.get(groupId);
        if (list != null) {
            list.remove(emitter);
            if (list.isEmpty()) {
                channels.remove(groupId, list);
            }
        }
    }
}
