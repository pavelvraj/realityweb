import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import App from "./App";

afterEach(cleanup);

describe("first setup flow", () => {
  beforeEach(() => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      text: async () => JSON.stringify({ configured: false, version: "0.1.0", csrfToken: "test-token" }),
    }));
  });

  it("shows setup and advances to the PostgreSQL step", async () => {
    render(<App />);
    expect(await screen.findByRole("heading", { name: "První nastavení RealityWeb" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /Pokračovat/ }));
    await waitFor(() => expect(screen.getByLabelText("Databáze")).toBeInTheDocument());
  });
});

describe("search result details", () => {
  it("keeps previous and next navigation inside the filtered result set", async () => {
    const first = {
      id: 1, sourceName: "Praha Reality", title: "Pražský byt", city: "Praha", propertyType: "BYT",
      offerType: "PRODEJ", price: 5000000, currency: "CZK", url: "https://example.com/1", fetchedAt: "2026-12-01T10:00:00Z",
    };
    const second = {
      id: 2, sourceName: "Brno Reality", title: "Dům v Brně", city: "Brno", propertyType: "DUM",
      offerType: "PRODEJ", price: 7000000, currency: "CZK", url: "https://example.com/2", fetchedAt: "2026-12-02T10:00:00Z",
    };
    const session = {
      id: 7, username: "test-user", role: "USER", language: "cs", mfaEnabled: false,
      csrfToken: "session-token", version: "0.1.1",
    };
    const json = (body: unknown, status = 200) => ({
      ok: status >= 200 && status < 300,
      status,
      text: async () => JSON.stringify(body),
    });
    vi.stubGlobal("fetch", vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url.endsWith("/api/public/bootstrap/status")) return json({ configured: true, version: "0.1.1", csrfToken: "bootstrap-token" });
      if (url.endsWith("/api/auth/session")) return json({ message: "Přihlášení vypršelo." }, 401);
      if (url.endsWith("/api/auth/login") && init?.method === "POST") return json(session);
      if (url.endsWith("/api/listings?q=Brno")) return json([second]);
      if (url.endsWith("/api/listings")) return json([first, second]);
      if (url.endsWith("/api/sources")) return json([]);
      return json({ message: "Unexpected request" }, 404);
    }));

    render(<App />);
    fireEvent.change(await screen.findByLabelText("Uživatelské jméno"), { target: { value: "test-user" } });
    fireEvent.change(screen.getByLabelText("Heslo"), { target: { value: "a-long-test-password" } });
    fireEvent.click(screen.getByRole("button", { name: /Přihlásit se/ }));

    fireEvent.change(await screen.findByLabelText("Klíčová slova"), { target: { value: "Brno" } });
    fireEvent.click(screen.getByRole("button", { name: /Zobrazit nabídky/ }));
    fireEvent.click(await screen.findByRole("button", { name: /Dům v Brně/ }));

    const dialog = await screen.findByRole("dialog", { name: "Detail nabídky" });
    expect(within(dialog).getByRole("heading", { name: "Dům v Brně" })).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("button", { name: "Další nabídka" }));
    expect(within(dialog).getByRole("heading", { name: "Dům v Brně" })).toBeInTheDocument();
  });
});
