package com.workmap.service;

import com.workmap.common.Hashes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 内存级 SSE 连接池：在线进度、改派与通知的实时推送，不依赖任何中间件。
 */
@Component
public class EventHub {

    private static final Logger log = LoggerFactory.getLogger(EventHub.class);
    private static final long TIMEOUT_MS = 30 * 60 * 1000L;
    private static final int MAX_EMITTERS_PER_USER = 3;

    private final ConcurrentHashMap<String, CopyOnWriteArrayList<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public SseEmitter subscribe(String userId) {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        CopyOnWriteArrayList<SseEmitter> list =
                emitters.computeIfAbsent(userId, k -> new CopyOnWriteArrayList<>());
        while (list.size() >= MAX_EMITTERS_PER_USER) {
            SseEmitter old = list.remove(0);
            try {
                old.complete();
            } catch (Exception ignored) {
            }
        }
        list.add(emitter);
        emitter.onCompletion(() -> remove(userId, emitter));
        emitter.onTimeout(() -> {
            remove(userId, emitter);
            emitter.complete();
        });
        emitter.onError(e -> remove(userId, emitter));
        try {
            emitter.send(SseEmitter.event().name("connected").data(Map.of("time", Hashes.now())));
        } catch (IOException e) {
            remove(userId, emitter);
        }
        return emitter;
    }

    public void sendToUser(String userId, String eventName, Object data) {
        List<SseEmitter> list = emitters.get(userId);
        if (list == null) {
            return;
        }
        for (SseEmitter emitter : list) {
            send(emitter, userId, eventName, data);
        }
    }

    public void broadcast(Collection<String> userIds, String eventName, Object data) {
        if (userIds == null) {
            return;
        }
        for (String userId : userIds) {
            sendToUser(userId, eventName, data);
        }
    }

    private void send(SseEmitter emitter, String userId, String eventName, Object data) {
        try {
            synchronized (emitter) {
                emitter.send(SseEmitter.event().name(eventName).data(data));
            }
        } catch (Exception e) {
            remove(userId, emitter);
        }
    }

    private void remove(String userId, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> list = emitters.get(userId);
        if (list != null) {
            list.remove(emitter);
            if (list.isEmpty()) {
                emitters.remove(userId, list);
            }
        }
    }

    public int onlineUsers() {
        return emitters.size();
    }

    public void disconnect(String userId) {
        CopyOnWriteArrayList<SseEmitter> list = emitters.remove(userId);
        if (list == null) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.complete();
            } catch (Exception ignored) {
            }
        }
    }

    public void disconnectAll() {
        for (String userId : emitters.keySet()) {
            disconnect(userId);
        }
    }

    @Scheduled(fixedDelay = 20_000)
    public void heartbeat() {
        emitters.forEach((userId, list) -> {
            for (SseEmitter emitter : list) {
                try {
                    synchronized (emitter) {
                        emitter.send(SseEmitter.event().comment("ping"));
                    }
                } catch (Exception e) {
                    remove(userId, emitter);
                    log.debug("SSE 连接已断开: {}", userId);
                }
            }
        });
    }
}