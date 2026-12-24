const CSRF_COOKIE = "XSRF-TOKEN";
const CSRF_HEADER = "X-XSRF-TOKEN";
const TIMEOUT_MS = 15_000;

export interface FieldError {
  field: string;
  message: string;
}

/** The server answered, but refused or failed the request. */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly fieldErrors: FieldError[];
  readonly retryAfterSeconds: number | null;

  constructor(
    status: number,
    code: string,
    message: string,
    fieldErrors: FieldError[] = [],
    retryAfterSeconds: number | null = null,
  ) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
    this.fieldErrors = fieldErrors;
    this.retryAfterSeconds = retryAfterSeconds;
  }
}

/** No answer arrived: offline, connection refused or timed out. */
export class NetworkError extends Error {
  constructor(cause: unknown) {
    super("Không kết nối được với máy chủ. Hãy kiểm tra mạng rồi thử lại.", {
      cause,
    });
    this.name = "NetworkError";
  }
}

export function isApiError(error: unknown, code: string): error is ApiError {
  return error instanceof ApiError && error.code === code;
}

export function errorMessage(error: unknown): string {
  return error instanceof ApiError || error instanceof NetworkError
    ? error.message
    : "Đã có lỗi xảy ra. Hãy thử lại.";
}

export async function apiGet<T>(path: string): Promise<T> {
  return readResult<T>(await send(path));
}

export async function apiPost<T>(path: string, body?: unknown): Promise<T> {
  const token = readCsrfToken() ?? (await fetchCsrfToken());
  try {
    return await postOnce<T>(path, body, token);
  } catch (error) {
    if (!isApiError(error, "CSRF_INVALID")) throw error;
    return postOnce<T>(path, body, await fetchCsrfToken());
  }
}

async function postOnce<T>(
  path: string,
  body: unknown,
  token: string,
): Promise<T> {
  const headers: Record<string, string> = { [CSRF_HEADER]: token };
  if (body !== undefined) headers["Content-Type"] = "application/json";
  const response = await send(path, {
    method: "POST",
    headers,
    ...(body !== undefined && { body: JSON.stringify(body) }),
  });
  return readResult<T>(response);
}

async function send(path: string, init: RequestInit = {}): Promise<Response> {
  try {
    return await fetch(path, {
      ...init,
      signal: AbortSignal.timeout(TIMEOUT_MS),
    });
  } catch (error) {
    throw new NetworkError(error);
  }
}

function readCsrfToken(): string | null {
  const prefix = `${CSRF_COOKIE}=`;
  const cookie = document.cookie
    .split("; ")
    .find((part) => part.startsWith(prefix));
  if (!cookie) return null;
  try {
    return decodeURIComponent(cookie.slice(prefix.length)) || null;
  } catch {
    return null;
  }
}

async function fetchCsrfToken(): Promise<string> {
  // The service keeps a cookie that is there, even one that is of no use.
  document.cookie = `${CSRF_COOKIE}=; Max-Age=0; Path=/`;
  await readResult(await send("/api/auth/csrf"));
  const token = readCsrfToken();
  if (!token) throw unknownError(0);
  return token;
}

async function readResult<T>(response: Response): Promise<T> {
  if (response.status === 204) return undefined as T;

  let body: unknown;
  try {
    body = await response.json();
  } catch (error) {
    // Anything but bad JSON means the connection broke while reading.
    if (error instanceof SyntaxError) throw unknownError(response.status);
    throw new NetworkError(error);
  }
  if (response.ok) return body as T;
  if (!isErrorBody(body)) throw unknownError(response.status);
  throw new ApiError(
    response.status,
    body.code,
    body.message,
    Array.isArray(body.errors) ? body.errors : [],
    readRetryAfter(response),
  );
}

function isErrorBody(
  body: unknown,
): body is { code: string; message: string; errors?: FieldError[] } {
  return (
    typeof body === "object" &&
    body !== null &&
    "code" in body &&
    typeof body.code === "string" &&
    "message" in body &&
    typeof body.message === "string"
  );
}

function readRetryAfter(response: Response): number | null {
  const seconds = Number(response.headers.get("Retry-After"));
  return Number.isFinite(seconds) && seconds > 0 ? seconds : null;
}

function unknownError(status: number) {
  return new ApiError(
    status,
    "UNKNOWN",
    "Máy chủ đang gặp sự cố. Hãy thử lại sau ít phút.",
  );
}
