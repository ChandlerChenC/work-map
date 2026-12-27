import { useEffect, useRef } from 'react';

export interface SseEvent {
  event: string;
  data: unknown;
}

export function useSse(onEvent: (event: SseEvent) => void, enabled: boolean) {
  const handlerRef = useRef(onEvent);
  handlerRef.current = onEvent;

  useEffect(() => {
    if (!enabled) {
      return;
    }
    const source = new EventSource('/api/events', { withCredentials: true });
    const names = ['notification', 'workspace_changed', 'task_reassigned_out'];
    const listeners: Array<{ name: string; fn: (e: MessageEvent) => void }> = [];
    for (const name of names) {
      const fn = (e: MessageEvent) => {
        let parsed: unknown = e.data;
        try {
          parsed = JSON.parse(e.data);
        } catch {
          // plain text payload
        }
        handlerRef.current({ event: name, data: parsed });
      };
      source.addEventListener(name, fn as EventListener);
      listeners.push({ name, fn });
    }
    source.onerror = () => {
      // 浏览器 EventSource 会自动重连，无需手动处理
    };
    return () => {
      for (const l of listeners) {
        source.removeEventListener(l.name, l.fn as EventListener);
      }
      source.close();
    };
  }, [enabled]);
}