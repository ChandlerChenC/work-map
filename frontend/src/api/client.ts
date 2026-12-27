export class ApiError extends Error {
  status: number;
  code: string;
  details: unknown;

  constructor(status: number, code: string, message: string, details?: unknown) {
    super(message);
    this.status = status;
    this.code = code;
    this.details = details;
  }
}

type Options = {
  method?: string;
  body?: unknown;
  signal?: AbortSignal;
};

async function request<T>(path: string, options: Options = {}): Promise<T> {
  const headers: Record<string, string> = {
    'X-Requested-With': 'WorkMap',
  };
  let body: BodyInit | undefined;
  if (options.body instanceof FormData) {
    body = options.body;
  } else if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json';
    body = JSON.stringify(options.body);
  }
  const response = await fetch(path, {
    method: options.method ?? 'GET',
    headers,
    body,
    credentials: 'same-origin',
    signal: options.signal,
  });
  if (!response.ok) {
    let code = 'HTTP_' + response.status;
    let message = response.statusText || '请求失败';
    let details: unknown;
    try {
      const data = await response.json();
      if (data && typeof data === 'object') {
        code = data.code ?? code;
        message = data.message ?? message;
        details = data.details;
      }
    } catch {
      // ignore non-json error body
    }
    if (response.status === 401) {
      window.dispatchEvent(new CustomEvent('workmap:unauthorized'));
    }
    throw new ApiError(response.status, code, message, details);
  }
  if (response.status === 204) {
    return undefined as T;
  }
  const contentType = response.headers.get('content-type') || '';
  if (contentType.includes('application/json')) {
    return (await response.json()) as T;
  }
  return (await response.text()) as unknown as T;
}

export const api = {
  get<T>(path: string, signal?: AbortSignal) {
    return request<T>(path, { signal });
  },
  post<T>(path: string, body?: unknown) {
    return request<T>(path, { method: 'POST', body });
  },
  patch<T>(path: string, body?: unknown) {
    return request<T>(path, { method: 'PATCH', body });
  },
  delete<T>(path: string, body?: unknown) {
    return request<T>(path, { method: 'DELETE', body });
  },
  upload<T>(path: string, form: FormData) {
    return request<T>(path, { method: 'POST', body: form });
  },
  async download(path: string, method: 'GET' | 'POST' = 'POST', body?: unknown): Promise<Blob> {
    const headers: Record<string, string> = { 'X-Requested-With': 'WorkMap' };
    let payload: BodyInit | undefined;
    if (body instanceof FormData) {
      payload = body;
    } else if (body !== undefined) {
      headers['Content-Type'] = 'application/json';
      payload = JSON.stringify(body);
    }
    const response = await fetch(path, {
      method,
      headers,
      body: payload,
      credentials: 'same-origin',
    });
    if (!response.ok) {
      let code = 'HTTP_' + response.status;
      let message = '下载失败';
      try {
        const data = await response.json();
        code = data.code ?? code;
        message = data.message ?? message;
      } catch {
        // ignore
      }
      throw new ApiError(response.status, code, message);
    }
    return response.blob();
  },
};

export function triggerDownload(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 5000);
}

export async function copyText(text: string) {
  if (navigator.clipboard?.writeText) {
    await navigator.clipboard.writeText(text);
    return;
  }
  const area = document.createElement('textarea');
  area.value = text;
  document.body.appendChild(area);
  area.select();
  document.execCommand('copy');
  area.remove();
}