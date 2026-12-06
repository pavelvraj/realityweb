export type Language = "cs" | "en";
export type Role = "ADMIN" | "USER";

export type UserSession = {
  id: number;
  username: string;
  role: Role;
  language: Language;
  mfaEnabled: boolean;
  csrfToken: string;
  version: string;
};

export type Listing = {
  id: number;
  sourceName: string;
  title: string;
  city: string;
  address?: string;
  propertyType: string;
  offerType: string;
  price?: number;
  currency: string;
  areaM2?: number;
  rooms?: string;
  description?: string;
  url: string;
  imageUrl?: string;
  fetchedAt: string;
};

export type Source = {
  id: number;
  name: string;
  baseUrl: string;
  state: string;
  listingCount: number;
  checkedAt?: string;
  selectors?: string;
};

export type PreviewListing = {
  externalId: string;
  title: string;
  city: string;
  area: string;
  rooms: string;
  price: string;
  description: string;
  url: string;
  imageUrl: string;
};

export type DiagnosticResult = {
  status: number;
  title: string;
  robotsAllowed: boolean;
  crawlDelaySeconds: number;
  message: string;
  suggestedSelectors?: Record<string, unknown>;
  sampleListings?: PreviewListing[];
  paginationSuggestion?: string;
};

export type Run = {
  id: number;
  name: string;
  status: "RUNNING" | "SUCCEEDED" | "FAILED" | "PARTIAL";
  startedAt: string;
  endedAt?: string;
  counts?: Record<string, number>;
  error?: string;
  requester?: string;
  recipientEmail?: string;
  filters?: Record<string, unknown>;
};

export type BootstrapStatus = {
  configured: boolean;
  version: string;
  csrfToken: string;
};

const apiRoot = new URL("api/", window.location.href).toString().replace(/\/$/, "");
let csrfToken = "";

export async function api<T>(path: string, init: RequestInit = {}): Promise<T> {
  const method = (init.method || "GET").toUpperCase();
  const headers = new Headers(init.headers);
  if (init.body && !headers.has("Content-Type")) headers.set("Content-Type", "application/json");
  if (!["GET", "HEAD", "OPTIONS"].includes(method) && csrfToken) headers.set("X-CSRF-Token", csrfToken);
  const response = await fetch(apiRoot + "/" + path.replace(/^\/+/, ""), {
    ...init,
    method,
    headers,
    credentials: "same-origin",
  });
  const bodyText = await response.text();
  let body: Record<string, unknown> = {};
  if (bodyText) {
    try {
      body = JSON.parse(bodyText) as Record<string, unknown>;
    } catch {
      body = { message: bodyText };
    }
  }
  if (typeof body.csrfToken === "string") csrfToken = body.csrfToken;
  if (!response.ok) {
    const message = typeof body.message === "string" ? body.message
      : typeof body.detail === "string" ? body.detail
      : "Požadavek se nepodařilo dokončit.";
    throw new Error(message);
  }
  return body as T;
}

export function setCsrfToken(token: string): void {
  csrfToken = token;
}

export function queryString(values: Record<string, string | number | undefined>): string {
  const params = new URLSearchParams();
  Object.entries(values).forEach(([key, value]) => {
    if (value !== undefined && String(value).trim() !== "") params.set(key, String(value));
  });
  const query = params.toString();
  return query ? "?" + query : "";
}
