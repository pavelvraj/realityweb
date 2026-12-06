import { useEffect, useMemo, useState } from "react";
import {
  Activity, ArrowLeft, ArrowRight, Bell, Building2, Check, ChevronDown, ChevronLeft,
  ChevronRight, CircleHelp, Clipboard, Clock3, Database, Download, Eye, Globe2, Home,
  Image, KeyRound, Languages, LayoutDashboard, LogOut, Mail, MapPin, Menu, Plus, Search, Settings2,
  ShieldCheck, SlidersHorizontal, Sparkles, Users, X,
} from "lucide-react";
import { api, queryString, setCsrfToken, type BootstrapStatus, type DiagnosticResult, type Language, type Listing, type PreviewListing, type Role, type Run, type Source, type UserSession } from "./api";

type Screen = "search" | "user-jobs" | "admin";
type AdminTab = "settings" | "sources" | "definitions" | "downloads" | "users" | "user-runs";
type UserTab = "subscriptions" | "sent";

const words = {
  cs: {
    app: "RealityWeb", search: "Vyhledávání", tasks: "Úlohy", admin: "Administrace",
    language: "Jazyk", signOut: "Odhlásit se", hello: "Dobrý den", searchTitle: "Najděte svůj nový domov",
    searchSub: "Prohledávejte nabídky z naučených realitních webů na jednom místě.",
    city: "Město nebo oblast", keywords: "Klíčová slova", allTypes: "Všechny typy", flat: "Byt", house: "Dům", land: "Pozemek",
    buy: "Koupě", rent: "Pronájem", maxPrice: "Cena do", anyPrice: "Bez limitu", apply: "Zobrazit nabídky",
    listings: "nabídek", sources: "aktivní weby", refreshed: "poslední aktualizace", matches: "Nalezené nabídky",
    sortRecent: "Nejnovější", emptyTitle: "Zatím tu nejsou žádné nabídky",
    emptyBody: "Až administrátor nastaví zdroje a první stahovací úlohu, výsledky se objeví právě tady.",
    perMonth: "/ měs.", detail: "Detail nabídky", openListing: "Otevřít původní inzerát",
    area: "Plocha", rooms: "Dispozice", source: "Zdroj", collected: "Staženo",
    userJobs: "Moje úlohy", subscriptions: "Zasílání nabídek", sent: "Odeslané nabídky",
    createJob: "Vytvořit zasílání", deliveryTitle: "Pravidelné zasílání nabídek",
    deliveryBody: "Nabídky se vyhledávají pouze v již stažených datech.",
    noSubscriptions: "Zatím nemáte žádné aktivní zasílání.", sentEmpty: "Zatím zde nejsou žádné odeslané nabídky.",
    name: "Název", email: "E-mail příjemce", frequency: "Jak často", daily: "Denně", weekly: "Týdně",
    sourcesSelect: "Zdroje", filter: "Filtr", save: "Uložit úlohu", cancel: "Zrušit", next: "Pokračovat",
    back: "Zpět", step: "Krok", chooseFilters: "Vyberte filtr", chooseSources: "Vyberte zdroje",
    delivery: "Doručení", confirmation: "Potvrzení", noSources: "Nejsou nastavené žádné zdroje.",
    adminTitle: "Přehled administrace", adminSub: "Nastavení zdrojů, plánů stahování a přístupů.",
    settings: "Nastavení systému", sourceTab: "Weby", definitions: "Definice úloh", downloads: "Úlohy stahování",
    users: "Uživatelé", userRuns: "Úlohy uživatelů", db: "PostgreSQL", smtp: "SMTP e-mail",
    connection: "Připojení", host: "Server", port: "Port", database: "Databáze", username: "Uživatelské jméno",
    password: "Heslo", sender: "Odesílatel", test: "Otestovat", saveSettings: "Uložit nastavení",
    protectedValue: "Uloženo bezpečně", addSource: "Přidat web", siteName: "Název webu", siteUrl: "Adresa webu",
    status: "Stav", offers: "Nabídky", lastCheck: "Poslední kontrola", actions: "Akce",
    noSourcesAdmin: "Zatím nejsou přidané žádné weby.", addDefinition: "Nová stahovací úloha",
    frequencyAdmin: "Interval", active: "Aktivní", paused: "Pozastaveno", diagnose: "Diagnostika",
    teach: "Naučit extrakci", runs: "Přehled běhů", requester: "Uživatel", started: "Zahájeno",
    result: "Výsledek", error: "Chyba", copyError: "Zkopírovat chybu", copied: "Zkopírováno",
    noRuns: "Zatím neproběhly žádné úlohy.", addUser: "Přidat uživatele", role: "Oprávnění",
    adminRole: "Administrátor", userRole: "Uživatel", createdAt: "Vytvořen",
    setupTitle: "První nastavení RealityWeb", setupSub: "Nastavte správce a připojení. Údaje se uloží šifrovaně.",
    adminAccount: "Účet správce", databaseSetup: "Databáze", emailSetup: "Odesílání e-mailů", finish: "Dokončení",
    adminEmail: "Kontaktní e-mail", confirmPassword: "Potvrdit heslo", testDatabase: "Otestovat databázi",
    dbAdminUsername: "PostgreSQL administrátor (volitelné)", dbAdminPassword: "Heslo administrátora PostgreSQL (volitelné)",
    dbAppUsername: "Přihlašovací jméno RealityWeb", dbAppPassword: "Heslo databázového účtu RealityWeb",
    dbSetupNote: "Přihlášení PostgreSQL správce je volitelné. Pokud ho nemáte, založte účet RealityWeb přes SSH jako root a tato dvě pole ponechte prázdná. Průvodce se pak připojí jen aplikačním účtem a vytvoří tabulky. Heslo root se do webu nezadává.",
    smtpSecurity: "Zabezpečení spojení", smtpSecurityNone: "Bez šifrování", smtpSecurityStartTls: "STARTTLS (obvykle port 587)", smtpSecurityTls: "TLS/SSL (obvykle port 465)",
    testEmail: "Odeslat zkušební e-mail", recipient: "Zkušební příjemce", encryptionNote: "Hesla DB a SMTP se ukládají šifrovaně mimo zdrojové soubory.",
    setupComplete: "Uložit konfiguraci a vytvořit správce", loginTitle: "Vítejte zpět", loginSub: "Přihlaste se do svého RealityWeb účtu.",
    login: "Přihlásit se", authenticator: "Kód z Authenticatoru", mfaHelp: "Zadejte šestimístný kód z ověřovací aplikace.",
    showPassword: "Zobrazit heslo", hidePassword: "Skrýt heslo", loading: "Načítám…", continue: "Pokračovat",
    wizard: "Průvodce", selector: "CSS selektor", cardSelector: "Selektor karty nabídky", titleSelector: "Selektor názvu",
    priceSelector: "Selektor ceny", linkSelector: "Selektor odkazu", preview: "Náhled extrakce",
    notConfigured: "Není nakonfigurováno", databaseOk: "Připojení, databázový účet i struktury jsou připravené.", messageSent: "Zkušební zpráva byla odeslána.",
    statusRunning: "Probíhá", statusDone: "Dokončeno", statusFailed: "Chyba", statusPartial: "Částečně",
    crawlerNote: "RealityWeb využívá pokročilé maskování automatizace, rotaci hlaviček prohlížeče, cookies a simulaci váhání uživatele pro ochranu proti anti-bot blokaci.",
    version: "Verze", searchPlaceholder: "Hledejte podle názvu, adresy nebo zdroje",
    userCount: "uživatelů", saveUser: "Vytvořit účet", mfa: "Vícefaktorové ověření",
  },
  en: {
    app: "RealityWeb", search: "Search", tasks: "Tasks", admin: "Administration",
    language: "Language", signOut: "Sign out", hello: "Hello", searchTitle: "Find your next home",
    searchSub: "Search listings from trained property websites in one place.",
    city: "City or area", keywords: "Keywords", allTypes: "All property types", flat: "Apartment", house: "House", land: "Land",
    buy: "Buy", rent: "Rent", maxPrice: "Price up to", anyPrice: "No limit", apply: "Show listings",
    listings: "listings", sources: "active sources", refreshed: "last refreshed", matches: "Matching listings",
    sortRecent: "Most recent", emptyTitle: "No listings yet",
    emptyBody: "Once an administrator configures sources and the first download job, results will appear here.",
    perMonth: "/ mo.", detail: "Listing details", openListing: "Open original listing",
    area: "Area", rooms: "Rooms", source: "Source", collected: "Collected",
    userJobs: "My tasks", subscriptions: "Offer delivery", sent: "Sent offers",
    createJob: "Create delivery", deliveryTitle: "Schedule offer delivery",
    deliveryBody: "Listings are matched from data that has already been collected.",
    noSubscriptions: "You do not have any active deliveries.", sentEmpty: "There are no sent offers yet.",
    name: "Name", email: "Recipient email", frequency: "How often", daily: "Daily", weekly: "Weekly",
    sourcesSelect: "Sources", filter: "Filters", save: "Save task", cancel: "Cancel", next: "Continue",
    back: "Back", step: "Step", chooseFilters: "Choose filters", chooseSources: "Choose sources",
    delivery: "Delivery", confirmation: "Confirmation", noSources: "No sources are configured.",
    adminTitle: "Administration overview", adminSub: "Manage sources, download schedules and access.",
    settings: "System settings", sourceTab: "Websites", definitions: "Job definitions", downloads: "Download runs",
    users: "Users", userRuns: "User tasks", db: "PostgreSQL", smtp: "SMTP email",
    connection: "Connection", host: "Server", port: "Port", database: "Database", username: "Username",
    password: "Password", sender: "Sender", test: "Test", saveSettings: "Save settings",
    protectedValue: "Stored securely", addSource: "Add website", siteName: "Website name", siteUrl: "Website URL",
    status: "Status", offers: "Listings", lastCheck: "Last checked", actions: "Actions",
    noSourcesAdmin: "No websites have been added.", addDefinition: "New download job",
    frequencyAdmin: "Interval", active: "Active", paused: "Paused", diagnose: "Diagnostics",
    teach: "Train extraction", runs: "Run history", requester: "User", started: "Started",
    result: "Result", error: "Error", copyError: "Copy error", copied: "Copied",
    noRuns: "No jobs have run yet.", addUser: "Add user", role: "Access",
    adminRole: "Administrator", userRole: "User", createdAt: "Created",
    setupTitle: "First RealityWeb setup", setupSub: "Set up an administrator and connections. Credentials are encrypted at rest.",
    adminAccount: "Administrator", databaseSetup: "Database", emailSetup: "Email delivery", finish: "Finish",
    adminEmail: "Contact email", confirmPassword: "Confirm password", testDatabase: "Test database",
    dbAdminUsername: "PostgreSQL administrator (optional)", dbAdminPassword: "PostgreSQL administrator password (optional)",
    dbAppUsername: "RealityWeb database username", dbAppPassword: "RealityWeb database password",
    dbSetupNote: "PostgreSQL administrator credentials are optional. If you do not have them, create the RealityWeb login over SSH as root and leave these two fields empty. The wizard will then connect only as the application login and create its tables. Do not enter the SSH root password here.",
    smtpSecurity: "Connection security", smtpSecurityNone: "None", smtpSecurityStartTls: "STARTTLS (usually port 587)", smtpSecurityTls: "TLS/SSL (usually port 465)",
    testEmail: "Send test email", recipient: "Test recipient", encryptionNote: "Database and SMTP passwords are stored encrypted outside source files.",
    setupComplete: "Save configuration and create administrator", loginTitle: "Welcome back", loginSub: "Sign in to your RealityWeb account.",
    login: "Sign in", authenticator: "Authenticator code", mfaHelp: "Enter the six-digit code from your authenticator.",
    showPassword: "Show password", hidePassword: "Hide password", loading: "Loading…", continue: "Continue",
    wizard: "Wizard", selector: "CSS selector", cardSelector: "Listing card selector", titleSelector: "Title selector",
    priceSelector: "Price selector", linkSelector: "Link selector", preview: "Preview extraction",
    notConfigured: "Not configured", databaseOk: "Database connection, login and schema are ready.", messageSent: "Test message was sent.",
    statusRunning: "Running", statusDone: "Completed", statusFailed: "Failed", statusPartial: "Partial",
    crawlerNote: "RealityWeb uses advanced automation masking, browser header rotation, cookie persistence, and human hesitation delays to protect against anti-bot blocking.",
    version: "Version", searchPlaceholder: "Search by title, address or source",
    userCount: "users", saveUser: "Create account", mfa: "Multi-factor authentication",
  },
} as const;

type Copy = typeof words.cs;
const t = (language: Language, key: keyof Copy): string => words[language][key];

const adminTabs: { id: AdminTab; icon: typeof Settings2 }[] = [
  { id: "settings", icon: Settings2 },
  { id: "sources", icon: Globe2 },
  { id: "definitions", icon: SlidersHorizontal },
  { id: "downloads", icon: Download },
  { id: "users", icon: Users },
  { id: "user-runs", icon: Activity },
];
const adminTabLabels: Record<AdminTab, keyof Copy> = {
  settings: "settings", sources: "sourceTab", definitions: "definitions",
  downloads: "downloads", users: "users", "user-runs": "userRuns",
};

function App() {
  const [bootstrap, setBootstrap] = useState<BootstrapStatus | null>(null);
  const [session, setSession] = useState<UserSession | null>(null);
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    let active = true;
    api<BootstrapStatus>("public/bootstrap/status")
      .then(async (status) => {
        if (!active) return;
        setBootstrap(status);
        setCsrfToken(status.csrfToken);
        if (status.configured) {
          try {
            const current = await api<UserSession>("auth/session");
            if (active) setSession(current);
          } catch {
            if (active) setSession(null);
          }
        }
      })
      .catch((cause: Error) => active && setError(cause.message))
      .finally(() => active && setBusy(false));
    return () => { active = false; };
  }, []);

  async function refreshBootstrap() {
    const status = await api<BootstrapStatus>("public/bootstrap/status");
    setBootstrap(status);
    setCsrfToken(status.csrfToken);
  }

  async function login(username: string, password: string, code: string) {
    setError("");
    try {
      const current = await api<UserSession & { mfaRequired?: boolean }>("auth/login", {
        method: "POST",
        body: JSON.stringify({ username, password, code }),
      });
      if (current.mfaRequired) throw new ApiMfaRequired("MFA_REQUIRED");
      setSession(current);
    } catch (cause) {
      if (cause instanceof ApiMfaRequired) throw cause;
      setError((cause as Error).message);
      throw cause;
    }
  }

  async function signOut() {
    try { await api("auth/logout", { method: "POST", body: "{}" }); } catch { /* session may have expired */ }
    setSession(null);
  }

  if (busy) return <div className="loading-screen"><div className="loading-mark"><Home size={21} /></div><span>{t("cs", "loading")}</span></div>;
  if (error && !bootstrap) return <ErrorScreen error={error} />;
  if (!bootstrap?.configured) return <SetupWizard version={bootstrap?.version || "unknown"} onComplete={refreshBootstrap} />;
  if (!session) return <Login onLogin={login} error={error} />;
  return <Workspace session={session} onSession={setSession} onSignOut={signOut} />;
}

class ApiMfaRequired extends Error {}

function ErrorScreen({ error }: { error: string }) {
  return <main className="center-screen"><div className="setup-card"><div className="brand-mark-large"><Home /></div><h1>RealityWeb</h1><p className="inline-error">{error}</p><p className="muted">Zkontrolujte, že běží server aplikace.</p><button className="button button-primary" onClick={() => window.location.reload()}>Obnovit stránku</button></div></main>;
}

function SetupWizard({ version, onComplete }: { version: string; onComplete: () => Promise<void> }) {
  const [language, setLanguage] = useState<Language>("cs");
  const [step, setStep] = useState(0);
  const [form, setForm] = useState({
    adminUsername: "admin", adminEmail: "", adminPassword: "", passwordConfirm: "",
    dbHost: "localhost", dbPort: "5432", dbName: "realityweb", dbAdminUsername: "", dbAdminPassword: "",
    dbUsername: "realityweb_app", dbPassword: "", smtpHost: "", smtpPort: "587", smtpSecurity: "STARTTLS",
    smtpUsername: "", smtpPassword: "", smtpFrom: "", testRecipient: "",
  });
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const copy = (key: keyof Copy) => t(language, key);
  const set = (key: keyof typeof form, value: string) => setForm((current) => ({ ...current, [key]: value }));

  async function request(path: string) {
    setBusy(true); setError(""); setMessage("");
    try {
      const result = await api<{ message?: string }>("public/bootstrap/" + path, { method: "POST", body: JSON.stringify(form) });
      setMessage(result.message || copy("databaseOk"));
      return true;
    } catch (cause) {
      setError((cause as Error).message);
      return false;
    } finally { setBusy(false); }
  }

  async function finish() {
    if (form.adminPassword.length < 14) return setError("Heslo musí mít alespoň 14 znaků.");
    if (form.adminPassword !== form.passwordConfirm) return setError("Hesla se neshodují.");
    const ok = await request("complete");
    if (ok) await onComplete();
  }

  return <main className="setup-layout">
    <aside className="setup-aside">
      <div className="setup-brand"><span className="brand-mark"><Home size={19} /></span><strong>RealityWeb</strong><small className="setup-version">{copy("version")} {version}</small></div>
      <div className="setup-aside-copy"><span className="eyebrow">REALITNÍ PŘEHLED</span><h1>Všechny nabídky. Jedno místo.</h1><p>Začněte propojením bezpečného úložiště, správcovského účtu a e-mailu.</p></div>
      <div className="setup-steps">
        {(["adminAccount", "databaseSetup", "emailSetup", "finish"] as const).map((key, index) =>
          <div className={"setup-step " + (step === index ? "current " : "") + (step > index ? "complete" : "")} key={key}>
            <span className="step-number">{step > index ? <Check size={14} /> : index + 1}</span><span>{copy(key)}</span>
          </div>)}
      </div>
      <div className="setup-footer"><ShieldCheck size={16} /> {copy("encryptionNote")}</div>
    </aside>
    <section className="setup-main">
      <div className="setup-language"><Languages size={16} /><button className={language === "cs" ? "selected" : ""} onClick={() => setLanguage("cs")}>Čeština</button><button className={language === "en" ? "selected" : ""} onClick={() => setLanguage("en")}>English</button></div>
      <div className="setup-content">
        <div className="setup-heading"><span className="eyebrow">KROK {step + 1} / 4</span><h2>{copy("setupTitle")}</h2><p>{copy("setupSub")}</p></div>
        {step === 0 && <div className="form-grid">
          <Field label={copy("username")} value={form.adminUsername} onChange={(v) => set("adminUsername", v)} />
          <Field label={copy("adminEmail")} type="email" value={form.adminEmail} onChange={(v) => set("adminEmail", v)} />
          <Field label={copy("password")} type="password" value={form.adminPassword} onChange={(v) => set("adminPassword", v)} hint="Minimálně 14 znaků." />
          <Field label={copy("confirmPassword")} type="password" value={form.passwordConfirm} onChange={(v) => set("passwordConfirm", v)} />
        </div>}
        {step === 1 && <div className="form-grid">
          <Field label={copy("host")} value={form.dbHost} onChange={(v) => set("dbHost", v)} />
          <Field label={copy("port")} value={form.dbPort} onChange={(v) => set("dbPort", v)} />
          <Field label={copy("database")} value={form.dbName} onChange={(v) => set("dbName", v)} />
          <div className="setup-note">{copy("dbSetupNote")}</div>
          <Field label={copy("dbAdminUsername")} value={form.dbAdminUsername} onChange={(v) => set("dbAdminUsername", v)} autoComplete="username" />
          <Field label={copy("dbAdminPassword")} type="password" value={form.dbAdminPassword} onChange={(v) => set("dbAdminPassword", v)} autoComplete="current-password" />
          <Field label={copy("dbAppUsername")} value={form.dbUsername} onChange={(v) => set("dbUsername", v)} required autoComplete="off" />
          <Field label={copy("dbAppPassword")} type="password" value={form.dbPassword} onChange={(v) => set("dbPassword", v)} required autoComplete="new-password" />
          <div className="form-row-action"><button className="button button-secondary" disabled={busy} onClick={() => void request("test-database")}><Database size={16} />{copy("testDatabase")}</button></div>
        </div>}
        {step === 2 && <div className="form-grid">
          <Field label={copy("host")} value={form.smtpHost} onChange={(v) => set("smtpHost", v)} />
          <Field label={copy("port")} value={form.smtpPort} onChange={(v) => set("smtpPort", v)} />
          <label className="field"><span>{copy("smtpSecurity")}</span><select value={form.smtpSecurity} onChange={(event) => set("smtpSecurity", event.target.value)}><option value="NONE">{copy("smtpSecurityNone")}</option><option value="STARTTLS">{copy("smtpSecurityStartTls")}</option><option value="TLS">{copy("smtpSecurityTls")}</option></select></label>
          <Field label={copy("username")} value={form.smtpUsername} onChange={(v) => set("smtpUsername", v)} />
          <Field label={copy("password")} type="password" value={form.smtpPassword} onChange={(v) => set("smtpPassword", v)} />
          <Field label={copy("sender")} type="email" value={form.smtpFrom} onChange={(v) => set("smtpFrom", v)} />
          <Field label={copy("recipient")} type="email" value={form.testRecipient} onChange={(v) => set("testRecipient", v)} />
          <div className="form-row-action"><button className="button button-secondary" disabled={busy} onClick={() => void request("test-smtp")}><Mail size={16} />{copy("testEmail")}</button></div>
        </div>}
        {step === 3 && <div className="review-card setup-review-card">
          <div className="setup-review-header"><div className="review-icon"><ShieldCheck size={22} /></div><div><h3>{copy("finish")}</h3><p>{language === "cs" ? "RealityWeb ověří připojení k PostgreSQL a SMTP, připraví tabulky a uloží účet správce." : "RealityWeb checks PostgreSQL and SMTP connections, prepares the tables, and saves the administrator account."}</p></div></div>
          <div className="setup-review-grid">
            <div className="setup-review-item"><span>{copy("adminAccount")}</span><strong>{form.adminUsername}</strong></div>
            <div className="setup-review-item"><span>{copy("database")}</span><strong>{form.dbName} · {form.dbHost}:{form.dbPort}</strong></div>
            <div className="setup-review-item"><span>{copy("dbAppUsername")}</span><strong>{form.dbUsername}</strong></div>
            <div className="setup-review-item"><span>{copy("smtp")}</span><strong>{form.smtpHost || "—"}:{form.smtpPort}</strong></div>
            <div className="setup-review-item"><span>{copy("smtpSecurity")}</span><strong>{form.smtpSecurity}</strong></div>
          </div>
        </div>}
        {message && <div className="form-success"><Check size={16} />{message}</div>}
        {error && <div className="form-error"><CircleHelp size={16} />{error}</div>}
        <div className="setup-controls">
          {step > 0 && <button className="button button-quiet" onClick={() => { setError(""); setStep(step - 1); }}><ArrowLeft size={16} />{copy("back")}</button>}
          <span className="controls-spacer" />
          {step < 3 ? <button className="button button-primary" onClick={() => { setError(""); setStep(step + 1); }}>{copy("next")}<ArrowRight size={16} /></button> :
            <button className="button button-primary" disabled={busy} onClick={() => void finish()}>{busy ? copy("loading") : copy("setupComplete")}<Check size={16} /></button>}
        </div>
      </div>
    </section>
  </main>;
}

function Login({ onLogin, error }: { onLogin: (username: string, password: string, code: string) => Promise<void>; error: string }) {
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [code, setCode] = useState("");
  const [mfa, setMfa] = useState(false);
  const [busy, setBusy] = useState(false);
  async function submit(event: React.FormEvent) {
    event.preventDefault(); setBusy(true);
    try { await onLogin(username, password, code); }
    catch (cause) { if (cause instanceof ApiMfaRequired) setMfa(true); }
    finally { setBusy(false); }
  }
  return <main className="login-layout">
    <div className="login-card">
      <div className="brand-mark-large"><Home size={24} /></div>
      <span className="eyebrow">REALITYWEB</span>
      <h1>{t("cs", "loginTitle")}</h1><p className="muted">{t("cs", "loginSub")}</p>
      <form onSubmit={(event) => void submit(event)} className="login-form">
        <Field label={t("cs", "username")} value={username} onChange={setUsername} autoComplete="username" />
        <Field label={t("cs", "password")} type="password" value={password} onChange={setPassword} autoComplete="current-password" />
        {mfa && <Field label={t("cs", "authenticator")} value={code} onChange={setCode} inputMode="numeric" />}
        {mfa && <p className="field-hint">{t("cs", "mfaHelp")}</p>}
        {error && <div className="form-error"><CircleHelp size={16} />{error}</div>}
        <button className="button button-primary button-wide" disabled={busy}>{busy ? t("cs", "loading") : t("cs", "login")}<ArrowRight size={16} /></button>
      </form>
      <div className="login-secure"><ShieldCheck size={15} /> Soukromý přístup bez veřejné registrace</div>
    </div>
  </main>;
}

function Workspace({ session, onSession, onSignOut }: { session: UserSession; onSession: (s: UserSession) => void; onSignOut: () => Promise<void> }) {
  const [screen, setScreen] = useState<Screen>("search");
  const [adminTab, setAdminTab] = useState<AdminTab>("settings");
  const [userTab, setUserTab] = useState<UserTab>("subscriptions");
  const [collapsed, setCollapsed] = useState(false);
  const [language, setLanguage] = useState<Language>(session.language || "cs");
  const [listings, setListings] = useState<Listing[]>([]);
  const [sources, setSources] = useState<Source[]>([]);
  const [runs, setRuns] = useState<Run[]>([]);
  const [selected, setSelected] = useState<number | null>(null);
  const [modalListings, setModalListings] = useState<Listing[]>([]);
  const [showJob, setShowJob] = useState(false);
  const [showAccount, setShowAccount] = useState(false);
  const [toast, setToast] = useState("");
  const isAdmin = session.role === "ADMIN";
  const copy = (key: keyof Copy) => t(language, key);

  useEffect(() => {
    api<Listing[]>("listings").then(setListings).catch(() => setListings([]));
    api<Source[]>(isAdmin ? "admin/sources" : "sources").then(setSources).catch(() => setSources([]));
    if (isAdmin) api<Run[]>("admin/runs/downloads").then(setRuns).catch(() => setRuns([]));
  }, [isAdmin]);

  async function changeLanguage(next: Language) {
    setLanguage(next);
    try {
      const updated = await api<UserSession>("account/language", { method: "PATCH", body: JSON.stringify({ language: next }) });
      onSession(updated);
    } catch { setToast(next === "cs" ? "Jazyk se nepodařilo uložit." : "Could not save language."); }
  }

  const selectedIndex = useMemo(() => modalListings.findIndex((item) => item.id === selected), [modalListings, selected]);
  function moveListing(direction: number) {
    if (!modalListings.length) return;
    const next = (selectedIndex + direction + modalListings.length) % modalListings.length;
    setSelected(modalListings[next].id);
  }

  return <div className={"app-shell " + (collapsed ? "nav-collapsed" : "")}>
    <aside className="sidebar">
      <button className="brand nav-toggle" title={copy("app")} onClick={() => setCollapsed(!collapsed)}>
        <span className="brand-mark"><Home size={18} /></span>
        <span className="brand-copy"><strong>RealityWeb</strong><small>{copy("version")} {session.version || " "}</small></span>
        <Menu size={16} className="brand-menu-icon" />
      </button>
      <div className="nav-caption">{isAdmin ? copy("admin") : copy("tasks")}</div>
      <NavButton icon={Search} label={copy("search")} active={screen === "search"} collapsed={collapsed} onClick={() => setScreen("search")} />
      {isAdmin ? <NavButton icon={LayoutDashboard} label={copy("admin")} active={screen === "admin"} collapsed={collapsed} onClick={() => setScreen("admin")} /> :
        <NavButton icon={Bell} label={copy("tasks")} active={screen === "user-jobs"} collapsed={collapsed} onClick={() => setScreen("user-jobs")} />}
      <div className="sidebar-spacer" />
      <div className="sidebar-language">
        <Languages size={16} /><span className="nav-label">{copy("language")}</span>
        {!collapsed && <div className="language-toggle"><button className={language === "cs" ? "active" : ""} onClick={() => void changeLanguage("cs")}>CS</button><button className={language === "en" ? "active" : ""} onClick={() => void changeLanguage("en")}>EN</button></div>}
      </div>
      <div className="sidebar-profile">
        <span className="avatar">{session.username.slice(0, 1).toUpperCase()}</span>
        {!collapsed && <span className="profile-copy"><strong>{session.username}</strong><small>{isAdmin ? copy("adminRole") : copy("userRole")}</small></span>}
        <button className="icon-button logout-button" title={copy("signOut")} onClick={() => void onSignOut()}><LogOut size={17} /></button>
      </div>
    </aside>
    <main className="main-panel">
      <header className="topbar"><div className="breadcrumbs"><span>{copy("app")}</span><ChevronRight size={14} /><strong>{screen === "search" ? copy("search") : screen === "admin" ? copy("admin") : copy("tasks")}</strong></div><div className="topbar-user"><span className="online-dot" /><span>{copy("hello")}, {session.username}</span><button className="avatar avatar-small" title={language === "cs" ? "Účet a MFA" : "Account and MFA"} onClick={() => setShowAccount(true)}>{session.username.slice(0, 1).toUpperCase()}</button></div></header>
      {screen === "search" && <SearchScreen listings={listings} sources={sources} language={language} onOpen={(id, resultSet) => { setModalListings(resultSet); setSelected(id); }} />}
      {screen === "user-jobs" && !isAdmin && <UserJobs language={language} tab={userTab} onTab={setUserTab} onCreate={() => setShowJob(true)} />}
      {screen === "admin" && isAdmin && <AdminScreen tab={adminTab} onTab={setAdminTab} language={language} sources={sources} runs={runs} onSources={setSources} />}
    </main>
    {selected !== null && modalListings[selectedIndex] && <ListingModal listing={modalListings[selectedIndex]} previous={() => moveListing(-1)} next={() => moveListing(1)} close={() => setSelected(null)} language={language} />}
    {showJob && <JobWizard language={language} sources={sources} onClose={() => setShowJob(false)} onSaved={() => { setShowJob(false); setToast(language === "cs" ? "Úloha byla uložena." : "Task saved."); }} />}
    {showAccount && <AccountModal session={session} language={language} onClose={() => setShowAccount(false)} onMfa={(enabled) => onSession({ ...session, mfaEnabled: enabled })} />}
    {toast && <div className="toast"><Check size={16} />{toast}<button className="icon-button" onClick={() => setToast("")}><X size={15} /></button></div>}
  </div>;
}

function AccountModal({ session, language, onClose, onMfa }: { session: UserSession; language: Language; onClose: () => void; onMfa: (enabled: boolean) => void }) {
  const [secret, setSecret] = useState("");
  const [uri, setUri] = useState("");
  const [code, setCode] = useState("");
  const [password, setPassword] = useState("");
  const [notice, setNotice] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const cs = language === "cs";

  async function begin() {
    setBusy(true); setError(""); setNotice("");
    try {
      const result = await api<{ secret: string; uri: string }>("account/mfa/start", { method: "POST", body: "{}" });
      setSecret(result.secret); setUri(result.uri);
    } catch (cause) { setError((cause as Error).message); }
    finally { setBusy(false); }
  }
  async function confirm() {
    setBusy(true); setError("");
    try {
      const result = await api<{ message: string }>("account/mfa/confirm", { method: "POST", body: JSON.stringify({ code }) });
      onMfa(true); setSecret(""); setUri(""); setCode(""); setNotice(result.message);
    } catch (cause) { setError((cause as Error).message); }
    finally { setBusy(false); }
  }
  async function disable() {
    setBusy(true); setError("");
    try {
      const result = await api<{ message: string }>("account/mfa/disable", { method: "POST", body: JSON.stringify({ password, code }) });
      onMfa(false); setPassword(""); setCode(""); setNotice(result.message);
    } catch (cause) { setError((cause as Error).message); }
    finally { setBusy(false); }
  }
  return <Modal title={cs ? "Zabezpečení účtu" : "Account security"} close={onClose}>
    <div className="account-summary"><span className="avatar account-avatar">{session.username.slice(0, 1).toUpperCase()}</span><div><strong>{session.username}</strong><small>{session.role === "ADMIN" ? t(language, "adminRole") : t(language, "userRole")}</small></div></div>
    <section className="mfa-panel"><div className="mfa-heading"><span className="settings-icon"><ShieldCheck size={18} /></span><div><h3>{t(language, "mfa")}</h3><p>{cs ? "Přihlášení doplní jednorázový šestimístný kód." : "Sign-in will require a one-time six-digit code."}</p></div><span className={"mfa-state " + (session.mfaEnabled ? "enabled" : "")}>{session.mfaEnabled ? (cs ? "ZAPNUTO" : "ON") : (cs ? "VYPNUTO" : "OFF")}</span></div>
      {!session.mfaEnabled && !secret && <button className="button button-secondary" disabled={busy} onClick={() => void begin()}><KeyRound size={15} />{cs ? "Nastavit Authenticator" : "Set up authenticator"}</button>}
      {!session.mfaEnabled && secret && <div className="mfa-setup"><p>{cs ? "V Authenticatoru přidejte účet ručně a zadejte tento tajný klíč:" : "Add an account manually in your authenticator and enter this secret key:"}</p><code>{secret}</code><details><summary>{cs ? "Zobrazit odkaz pro import" : "Show import URI"}</summary><textarea readOnly value={uri} rows={3} /></details><Field label={t(language, "authenticator")} value={code} onChange={setCode} inputMode="numeric" /><button className="button button-primary" disabled={busy || code.length !== 6} onClick={() => void confirm()}>{cs ? "Ověřit a zapnout" : "Verify and enable"}<Check size={15} /></button></div>}
      {session.mfaEnabled && <div className="mfa-setup"><Field label={t(language, "password")} type="password" value={password} onChange={setPassword} /><Field label={t(language, "authenticator")} value={code} onChange={setCode} inputMode="numeric" /><button className="button button-secondary" disabled={busy || !password || code.length !== 6} onClick={() => void disable()}>{cs ? "Vypnout MFA" : "Disable MFA"}</button></div>}
    </section>
    {notice && <div className="form-success"><Check size={15} />{notice}</div>}
    {error && <div className="form-error"><CircleHelp size={15} />{error}</div>}
  </Modal>;
}

function NavButton({ icon: Icon, label, active, collapsed, onClick }: { icon: typeof Search; label: string; active: boolean; collapsed: boolean; onClick: () => void }) {
  return <button className={"nav-item " + (active ? "active" : "")} title={collapsed ? label : undefined} onClick={onClick}><Icon size={18} /><span className="nav-label">{label}</span></button>;
}

function SearchScreen({ listings, sources, language, onOpen }: { listings: Listing[]; sources: Source[]; language: Language; onOpen: (id: number, resultSet: Listing[]) => void }) {
  const [city, setCity] = useState("");
  const [type, setType] = useState("");
  const [offer, setOffer] = useState("");
  const [maxPrice, setMaxPrice] = useState("");
  const [query, setQuery] = useState("");
  const [results, setResults] = useState(listings);
  const copy = (key: keyof Copy) => t(language, key);
  useEffect(() => { setResults(listings); }, [listings]);
  async function search() {
    try {
      const rows = await api<Listing[]>("listings" + queryString({ city, propertyType: type, offerType: offer, maxPrice, q: query }));
      setResults(rows);
    } catch { setResults([]); }
  }
  return <div className="page-content">
    <div className="welcome-row"><div><span className="eyebrow">REALITYWEB / SEARCH</span><h1>{copy("searchTitle")}</h1><p>{copy("searchSub")}</p></div><div className="welcome-art"><Building2 size={54} strokeWidth={1.2} /><span /><span /></div></div>
    <section className="filter-panel">
      <div className="filter-heading"><span className="filter-icon"><SlidersHorizontal size={17} /></span><div><strong>{copy("search")}</strong><small>Upřesněte parametry nabídky</small></div></div>
      <div className="search-fields">
        <Field label={copy("city")} value={city} onChange={setCity} placeholder="Praha, Brno…" compact />
        <Field label={copy("keywords")} value={query} onChange={setQuery} placeholder={copy("searchPlaceholder")} compact />
        <label className="field"><span>{copy("allTypes")}</span><select value={type} onChange={(event) => setType(event.target.value)}><option value="">{copy("allTypes")}</option><option value="BYT">{copy("flat")}</option><option value="DUM">{copy("house")}</option><option value="POZEMEK">{copy("land")}</option></select></label>
        <label className="field"><span>Typ nabídky</span><select value={offer} onChange={(event) => setOffer(event.target.value)}><option value="">Koupě i pronájem</option><option value="PRODEJ">{copy("buy")}</option><option value="PRONAJEM">{copy("rent")}</option></select></label>
        <label className="field"><span>{copy("maxPrice")}</span><select value={maxPrice} onChange={(event) => setMaxPrice(event.target.value)}><option value="">{copy("anyPrice")}</option><option value="5000000">5 000 000 Kč</option><option value="10000000">10 000 000 Kč</option><option value="20000000">20 000 000 Kč</option></select></label>
        <button className="button button-primary search-button" onClick={() => void search()}><Search size={16} />{copy("apply")}</button>
      </div>
    </section>
    <div className="metric-row">
      <Metric icon={Home} value={String(results.length)} label={copy("listings")} />
      <Metric icon={Globe2} value={String(sources.filter((source) => source.state === "ACTIVE").length)} label={copy("sources")} />
      <Metric icon={Clock3} value="—" label={copy("refreshed")} />
    </div>
    <div className="section-heading"><div><h2>{copy("matches")}</h2><span className="count-badge">{results.length}</span></div><button className="sort-button">{copy("sortRecent")}<ChevronDown size={15} /></button></div>
    {results.length === 0 ? <div className="empty-state"><div className="empty-illustration"><Home size={31} /><span className="window-one" /><span className="window-two" /></div><h3>{copy("emptyTitle")}</h3><p>{copy("emptyBody")}</p><div className="empty-source-note"><Sparkles size={15} /> {copy("crawlerNote")}</div></div> :
      <div className="listing-grid">{results.map((listing) => <ListingCard key={listing.id} listing={listing} onClick={() => onOpen(listing.id, results)} language={language} />)}</div>}
  </div>;
}

function Metric({ icon: Icon, value, label }: { icon: typeof Home; value: string; label: string }) {
  return <div className="metric-card"><span className="metric-icon"><Icon size={17} /></span><strong>{value}</strong><span>{label}</span></div>;
}

function ListingCard({ listing, onClick, language }: { listing: Listing; onClick: () => void; language: Language }) {
  return <button className="listing-card" onClick={onClick}>
    <div className="listing-photo" style={listing.imageUrl ? { backgroundImage: "linear-gradient(180deg, transparent 55%, rgba(12,30,24,.35)), url(" + JSON.stringify(listing.imageUrl) + ")" } : undefined}>
      {!listing.imageUrl && <Building2 size={42} strokeWidth={1.1} />}
      <span className="photo-tag">{listing.offerType === "PRONAJEM" ? t(language, "rent") : t(language, "buy")}</span>
      <span className="photo-source">{listing.sourceName || "RealityWeb"}</span>
    </div>
    <div className="listing-body"><div className="listing-price">{money(listing.price, listing.currency, language)}{listing.offerType === "PRONAJEM" && <small>{t(language, "perMonth")}</small>}</div>
      <h3>{listing.title}</h3><p className="listing-location">{listing.city}{listing.address ? " · " + listing.address : ""}</p>
      <div className="listing-specs"><span><Home size={14} />{listing.rooms || listing.propertyType}</span>{listing.areaM2 && <span><span className="area-icon">m²</span>{listing.areaM2} m²</span>}</div>
    </div>
  </button>;
}

function UserJobs({ language, tab, onTab, onCreate }: { language: Language; tab: UserTab; onTab: (tab: UserTab) => void; onCreate: () => void }) {
  const [runs, setRuns] = useState<Run[]>([]);
  const [definitions, setDefinitions] = useState<{ id: number; name: string; frequency: string; active: boolean; email: string }[]>([]);
  const [selectedRun, setSelectedRun] = useState<Run | null>(null);
  const copy = (key: keyof Copy) => t(language, key);
  useEffect(() => {
    const endpoint = tab === "sent" ? "user/runs" : "user/jobs";
    api<Run[] | typeof definitions>(endpoint).then((value) => {
      if (tab === "sent") setRuns(value as Run[]);
      else setDefinitions(value as typeof definitions);
    }).catch(() => undefined);
  }, [tab]);
  return <div className="page-content">
    <div className="page-title-row"><div><span className="eyebrow">REALITYWEB / {copy("tasks")}</span><h1>{copy("userJobs")}</h1><p>{copy("deliveryBody")}</p></div>{tab === "subscriptions" && <button className="button button-primary" onClick={onCreate}><Plus size={16} />{copy("createJob")}</button>}</div>
    <div className="tabs-row user-tabs"><button className={tab === "subscriptions" ? "active" : ""} onClick={() => onTab("subscriptions")}><Bell size={16} />{copy("subscriptions")}</button><button className={tab === "sent" ? "active" : ""} onClick={() => onTab("sent")}><Mail size={16} />{copy("sent")}</button></div>
    {tab === "subscriptions" && (definitions.length ? <div className="panel table-panel"><table><thead><tr><th>{copy("name")}</th><th>{copy("frequency")}</th><th>{copy("email")}</th><th>{copy("status")}</th></tr></thead><tbody>{definitions.map((item) => <tr key={item.id}><td>{item.name}</td><td>{item.frequency}</td><td>{item.email}</td><td><StatusBadge state={item.active ? "SUCCEEDED" : "PARTIAL"} language={language} /></td></tr>)}</tbody></table></div> : <div className="empty-state compact-empty"><div className="empty-illustration"><Bell size={27} /></div><h3>{copy("noSubscriptions")}</h3><p>{copy("deliveryBody")}</p><button className="button button-secondary" onClick={onCreate}><Plus size={16} />{copy("createJob")}</button></div>)}
    {tab === "sent" && (runs.length ? <RunTable runs={runs} language={language} onSelect={setSelectedRun} /> : <div className="empty-state compact-empty"><div className="empty-illustration"><Mail size={27} /></div><h3>{copy("sentEmpty")}</h3><p>{copy("deliveryBody")}</p></div>)}
    {selectedRun && <RunModal run={selectedRun} language={language} close={() => setSelectedRun(null)} />}
  </div>;
}

function AdminScreen({ tab, onTab, language, sources, runs, onSources }: { tab: AdminTab; onTab: (tab: AdminTab) => void; language: Language; sources: Source[]; runs: Run[]; onSources: (sources: Source[]) => void }) {
  const copy = (key: keyof Copy) => t(language, key);
  const selectedTab = adminTabs.find((item) => item.id === tab)!;
  const [selectedRun, setSelectedRun] = useState<Run | null>(null);
  return <div className="page-content admin-page">
    <div className="page-title-row"><div><span className="eyebrow">REALITYWEB / ADMIN</span><h1>{copy("adminTitle")}</h1><p>{copy("adminSub")}</p></div><span className="admin-verified"><ShieldCheck size={15} /> ADMIN</span></div>
    <div className="admin-layout">
      <nav className="admin-nav">{adminTabs.map(({ id, icon: Icon }) => <button key={id} className={tab === id ? "active" : ""} onClick={() => onTab(id)}><Icon size={16} /><span>{copy(adminTabLabels[id])}</span><ChevronRight size={14} className="admin-chevron" /></button>)}</nav>
      <section className="admin-content"><div className="admin-content-heading"><div className="admin-content-icon"><selectedTab.icon size={18} /></div><div><h2>{copy(adminTabLabels[tab])}</h2><p>{tab === "sources" ? copy("crawlerNote") : copy("adminSub")}</p></div></div>
        {tab === "settings" && <SettingsPanel language={language} />}
        {tab === "sources" && <SourcesPanel language={language} sources={sources} onSources={onSources} />}
        {tab === "definitions" && <DefinitionsPanel language={language} sources={sources} />}
        {tab === "downloads" && (runs.length ? <RunTable runs={runs} language={language} onSelect={setSelectedRun} /> : <div className="inline-empty"><Download size={18} />{copy("noRuns")}</div>)}
        {tab === "user-runs" && <UserRunsPanel language={language} />}
        {tab === "users" && <UsersPanel language={language} />}
      </section>
    </div>
    {selectedRun && <RunModal run={selectedRun} language={language} close={() => setSelectedRun(null)} />}
  </div>;
}

function SettingsPanel({ language }: { language: Language }) {
  const [settings, setSettings] = useState<Record<string, string>>({});
  const [message, setMessage] = useState("");
  const [changeDbPassword, setChangeDbPassword] = useState(false);
  const [changeSmtpPassword, setChangeSmtpPassword] = useState(false);
  const copy = (key: keyof Copy) => t(language, key);
  useEffect(() => { api<Record<string, string>>("admin/settings").then(setSettings).catch(() => undefined); }, []);
  async function save(kind: "database" | "smtp") {
    try {
      await api("admin/settings/" + kind, { method: "PUT", body: JSON.stringify(settings) });
      setMessage(language === "cs" ? "Nastavení bylo bezpečně uloženo." : "Settings were saved securely.");
    } catch (cause) { setMessage((cause as Error).message); }
  }
  const update = (key: string, value: string) => setSettings((current) => ({ ...current, [key]: value }));
  return <div className="settings-grid">
    <section className="settings-card"><div className="settings-card-title"><span className="settings-icon"><Database size={18} /></span><div><h3>{copy("db")}</h3><p>{copy("connection")}</p></div><span className="settings-status">● OK</span></div>
      <div className="form-grid compact-grid"><Field label={copy("host")} value={settings.dbHost || ""} onChange={(v) => update("dbHost", v)} compact /><Field label={copy("port")} value={settings.dbPort || ""} onChange={(v) => update("dbPort", v)} compact /><Field label={copy("database")} value={settings.dbName || ""} onChange={(v) => update("dbName", v)} compact /><Field label={copy("username")} value={settings.dbUsername || ""} onChange={(v) => update("dbUsername", v)} compact /><div className="protected-field"><KeyRound size={15} /><span>{copy("protectedValue")}</span><button type="button" className="button button-quiet button-small" onClick={() => setChangeDbPassword(!changeDbPassword)}>{language === "cs" ? "Změnit" : "Change"}</button></div>{changeDbPassword && <Field label={copy("password")} type="password" value={settings.dbPassword || ""} onChange={(v) => update("dbPassword", v)} compact />}</div>
      <div className="settings-card-actions"><button className="button button-secondary" onClick={() => void save("database")}>{copy("saveSettings")}</button><button className="button button-quiet" onClick={() => void api("admin/settings/test-database", { method: "POST", body: "{}" }).then(() => setMessage(copy("databaseOk"))).catch((e) => setMessage(e.message))}>{copy("test")}</button></div>
    </section>
    <section className="settings-card"><div className="settings-card-title"><span className="settings-icon amber"><Mail size={18} /></span><div><h3>{copy("smtp")}</h3><p>Bezpečné odesílání uživatelských nabídek.</p></div></div>
      <div className="form-grid compact-grid"><Field label={copy("host")} value={settings.smtpHost || ""} onChange={(v) => update("smtpHost", v)} compact /><Field label={copy("port")} value={settings.smtpPort || ""} onChange={(v) => update("smtpPort", v)} compact /><label className="field field-compact"><span>{copy("smtpSecurity")}</span><select value={settings.smtpSecurity || "STARTTLS"} onChange={(event) => update("smtpSecurity", event.target.value)}><option value="NONE">{copy("smtpSecurityNone")}</option><option value="STARTTLS">{copy("smtpSecurityStartTls")}</option><option value="TLS">{copy("smtpSecurityTls")}</option></select></label><Field label={copy("username")} value={settings.smtpUsername || ""} onChange={(v) => update("smtpUsername", v)} compact /><Field label={copy("sender")} value={settings.smtpFrom || ""} onChange={(v) => update("smtpFrom", v)} compact /><div className="protected-field"><KeyRound size={15} /><span>{copy("protectedValue")}</span><button type="button" className="button button-quiet button-small" onClick={() => setChangeSmtpPassword(!changeSmtpPassword)}>{language === "cs" ? "Změnit" : "Change"}</button></div>{changeSmtpPassword && <Field label={copy("password")} type="password" value={settings.smtpPassword || ""} onChange={(v) => update("smtpPassword", v)} compact />}</div>
      <div className="settings-card-actions"><button className="button button-secondary" onClick={() => void save("smtp")}>{copy("saveSettings")}</button><button className="button button-quiet" onClick={() => void api("admin/settings/test-smtp", { method: "POST", body: "{}" }).then(() => setMessage(copy("messageSent"))).catch((e) => setMessage(e.message))}>{copy("test")}</button></div>
    </section>
    {message && <div className="form-success wide-message"><Check size={16} />{message}</div>}
  </div>;
}

function SourcesPanel({ language, sources, onSources }: { language: Language; sources: Source[]; onSources: (sources: Source[]) => void }) {
  const [showForm, setShowForm] = useState(false);
  const [name, setName] = useState("");
  const [url, setUrl] = useState("");
  const [editing, setEditing] = useState<Source | null>(null);
  const [training, setTraining] = useState<Source | null>(null);
  const [diagnosing, setDiagnosing] = useState<number | null>(null);
  const [notice, setNotice] = useState("");
  const copy = (key: keyof Copy) => t(language, key);
  async function addSource(event: React.FormEvent) {
    event.preventDefault();
    try {
      const saved = await api<Source>(editing ? "admin/sources/" + editing.id : "admin/sources", {
        method: editing ? "PUT" : "POST", body: JSON.stringify({ name, baseUrl: url }),
      });
      onSources(editing ? sources.map((source) => source.id === saved.id ? saved : source) : [saved, ...sources]);
      setName(""); setUrl(""); setEditing(null); setShowForm(false);
    } catch (cause) { setNotice((cause as Error).message); }
  }
  function edit(source: Source) {
    setEditing(source); setName(source.name); setUrl(source.baseUrl); setShowForm(true);
  }
  async function remove(source: Source) {
    if (!window.confirm(language === "cs" ? "Odstranit tento web a jeho stažené nabídky?" : "Remove this website and its collected listings?")) return;
    try {
      await api("admin/sources/" + source.id, { method: "DELETE", body: "{}" });
      onSources(sources.filter((item) => item.id !== source.id));
    } catch (cause) { setNotice((cause as Error).message); }
  }
  async function diagnose(source: Source) {
    setDiagnosing(source.id); setNotice("");
    try { const result = await api<{ message: string }>("admin/sources/" + source.id + "/diagnose", { method: "POST", body: "{}" }); setNotice(result.message); }
    catch (cause) { setNotice((cause as Error).message); }
    finally { setDiagnosing(null); }
  }
  return <div className="admin-table-wrap">
    <div className="table-toolbar"><span>{sources.length} {copy("sources")}</span><button className="button button-primary button-small" onClick={() => { setEditing(null); setName(""); setUrl(""); setShowForm(!showForm); }}><Plus size={15} />{copy("addSource")}</button></div>
    {showForm && <form className="source-add-form" onSubmit={(event) => void addSource(event)}><Field label={copy("siteName")} value={name} onChange={setName} required /><Field label={copy("siteUrl")} value={url} onChange={setUrl} placeholder="https://example.cz" required /><button className="button button-primary button-small"><Check size={15} />{copy("save")}</button></form>}
    {notice && <div className="notice-bar"><CircleHelp size={15} />{notice}</div>}
    {sources.length === 0 ? <div className="inline-empty"><Globe2 size={18} />{copy("noSourcesAdmin")}</div> :
      <div className="table-scroll"><table><thead><tr><th>{copy("siteName")}</th><th>{copy("siteUrl")}</th><th>{copy("offers")}</th><th>{copy("status")}</th><th>{copy("actions")}</th></tr></thead><tbody>{sources.map((source) => <tr key={source.id}><td><strong>{source.name}</strong></td><td className="table-url">{source.baseUrl}</td><td>{source.listingCount}</td><td><StatusBadge state={source.state === "ACTIVE" ? "SUCCEEDED" : "PARTIAL"} language={language} /></td><td><button className="button button-quiet button-small" disabled={diagnosing === source.id} onClick={() => void diagnose(source)}><Activity size={14} />{diagnosing === source.id ? copy("loading") : copy("diagnose")}</button><button className="button button-quiet button-small" onClick={() => setTraining(source)}><Sparkles size={14} />{copy("teach")}</button><button className="button button-quiet button-small" onClick={() => edit(source)}>{language === "cs" ? "Upravit" : "Edit"}</button><button className="button button-quiet button-small danger-quiet" onClick={() => void remove(source)}>{language === "cs" ? "Smazat" : "Delete"}</button></td></tr>)}</tbody></table></div>}
    <div className="crawl-note"><ShieldCheck size={16} />{copy("crawlerNote")}</div>
    {training && <TrainingModal source={training} language={language} close={() => setTraining(null)} onSaved={() => {
      onSources(sources.map((source) => source.id === training.id ? { ...source, state: "ACTIVE" } : source));
      setTraining(null);
    }} />}
  </div>;
}

type SourceSelectors = {
  cards: string;
  title: string;
  price: string;
  link: string;
  city: string;
  area: string;
  rooms: string;
  description: string;
  image: string;
  propertyType: string;
  offerType: string;
  stealth: boolean;
  browserProfile: string;
  minDelay: number;
  maxDelay: number;
  idSelector: string;
  idPattern: string;
  paginationPattern: string;
  maxPages: number;
  cityParam: string;
  maxPriceParam: string;
};

function TrainingModal({ source, language, close, onSaved }: { source: Source; language: Language; close: () => void; onSaved: () => void }) {
  const [selectors, setSelectors] = useState<SourceSelectors>(() => {
    const base: SourceSelectors = {
      cards: "", title: "", price: "", link: "", city: "", area: "", rooms: "", description: "", image: "",
      propertyType: "BYT", offerType: "PRODEJ",
      stealth: true, browserProfile: "AUTO", minDelay: 2, maxDelay: 5,
      idSelector: "", idPattern: "",
      paginationPattern: "", maxPages: 1,
      cityParam: "", maxPriceParam: "",
    };
    if (source.selectors) {
      try {
        const parsed = (typeof source.selectors === "string" ? JSON.parse(source.selectors) : source.selectors) as Partial<SourceSelectors>;
        return { ...base, ...parsed };
      } catch { /* fallback to base */ }
    }
    return base;
  });
  const [diagnostic, setDiagnostic] = useState("");
  const [preview, setPreview] = useState<PreviewListing[]>([]);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const cs = language === "cs";

  const set = <K extends keyof SourceSelectors>(key: K, value: SourceSelectors[K]) =>
    setSelectors((current: SourceSelectors) => ({ ...current, [key]: value }));

  const setNum = (key: "minDelay" | "maxDelay" | "maxPages", value: string) => {
    const num = parseInt(value, 10);
    const minVal = 1;
    const maxVal = key === "maxPages" ? 10 : 60;
    setSelectors((current: SourceSelectors) => ({ ...current, [key]: Number.isNaN(num) ? minVal : Math.max(minVal, Math.min(maxVal, num)) }));
  };

  async function runAnalysis() {
    setBusy(true); setError(""); setDiagnostic("");
    try {
      const result = await api<DiagnosticResult>("admin/sources/" + source.id + "/diagnose", {
        method: "POST",
        body: JSON.stringify(selectors),
      });
      setDiagnostic(result.message + (result.title ? " · " + result.title : ""));
      if (result.suggestedSelectors) {
        setSelectors((current) => ({
          ...current,
          ...(result.suggestedSelectors as Partial<SourceSelectors>),
        }));
      }
      if (result.sampleListings && result.sampleListings.length > 0) {
        setPreview(result.sampleListings);
      }
    } catch (cause) {
      setError((cause as Error).message);
    } finally {
      setBusy(false);
    }
  }

  async function loadPreview() {
    setBusy(true); setError("");
    try {
      const rows = await api<PreviewListing[]>("admin/sources/" + source.id + "/preview", {
        method: "POST", body: JSON.stringify(selectors),
      });
      setPreview(rows);
      if (!rows.length) {
        setError(cs ? "Selektory nenašly žádné karty. Upravte je a zkuste náhled znovu." : "No cards matched these selectors. Adjust them and preview again.");
      }
    } catch (cause) {
      setError((cause as Error).message);
    } finally {
      setBusy(false);
    }
  }

  async function saveTraining() {
    setBusy(true); setError("");
    try {
      await api("admin/sources/" + source.id + "/train", {
        method: "POST", body: JSON.stringify({ selectors, confirmed: true }),
      });
      onSaved();
    } catch (cause) {
      setError((cause as Error).message);
    } finally {
      setBusy(false);
    }
  }

  useEffect(() => {
    if (!source.selectors || source.selectors === "{}" || source.selectors.trim() === "") {
      void runAnalysis();
    } else {
      void loadPreview();
    }
  }, []);

  return <Modal title={(cs ? "Průvodce učením extrakce · " : "Extraction Training Wizard · ") + source.name} close={close} wide>
    <div className="training-split">
      {/* LEVÝ PANEL: NÁHLED POLOŽEK ZE STRÁNKY */}
      <div className="training-left-pane">
        <div className="pane-header">
          <h3><Eye size={15} /> {cs ? "Náhled položek ze stránky" : "Extracted Items Preview"}</h3>
          <span className="badge-count">{preview.length} {cs ? "nabídek" : "listings"}</span>
        </div>
        <div className="pane-scroll">
          {preview.length === 0 ? (
            <div className="empty-preview-prompt">
              <Sparkles size={28} />
              <p>{cs ? "Spusťte automatickou analýzu vpravo pro automatické zjištění nabídek z webu." : "Run automatic analysis on the right to detect listings from the website."}</p>
            </div>
          ) : (
            <div className="preview-card-list">
              {preview.map((item, idx) => (
                <div key={idx} className="preview-listing-card">
                  {item.imageUrl ? (
                    <div className="preview-card-img"><img src={item.imageUrl} alt={item.title} /></div>
                  ) : (
                    <div className="preview-card-img-placeholder"><Image size={18} /></div>
                  )}
                  <div className="preview-card-content">
                    <div className="preview-card-title-row">
                      <a href={item.url} target="_blank" rel="noopener noreferrer" className="preview-card-title" title={item.title}>
                        {item.title || (cs ? "Bez názvu" : "Untitled")}
                      </a>
                      {item.externalId && <span className="preview-card-id" title={cs ? "Unikátní ID serveru" : "Server Unique ID"}>ID: {item.externalId}</span>}
                    </div>
                    <div className="preview-card-badges">
                      {item.price && <span className="preview-badge price">{item.price}</span>}
                      {item.city && <span className="preview-badge city"><MapPin size={10} /> {item.city}</span>}
                      {item.rooms && <span className="preview-badge rooms">{item.rooms}</span>}
                      {item.area && <span className="preview-badge area">{item.area}</span>}
                    </div>
                    {item.description && <p className="preview-card-desc">{item.description}</p>}
                    <div className="preview-card-url"><small>{item.url}</small></div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>

      {/* PRAVÝ PANEL: ANALÝZA & PARAMETRY S MOŽNOSTÍ ÚPRAVY */}
      <div className="training-right-pane">
        <div className="pane-header">
          <h3><SlidersHorizontal size={15} /> {cs ? "Analýza a parametry extrakce" : "Analysis & Extraction Config"}</h3>
          <button className="button button-secondary button-small" disabled={busy} onClick={() => void runAnalysis()}>
            <Sparkles size={13} />
            {busy ? (cs ? "Analyzuji…" : "Analyzing…") : (cs ? "Auto-analýza" : "Auto-analysis")}
          </button>
        </div>
        <div className="pane-scroll">
          {diagnostic && (
            <div className="auto-analysis-banner">
              <Check size={16} />
              <p>{diagnostic}</p>
            </div>
          )}

          <div className="training-section-title"><Sparkles size={13} /> {cs ? "CSS selektory nabídek a údajů" : "CSS Card & Field Selectors"}</div>
          <p className="training-section-help">{cs ? "Automaticky identifikované selektory. Položky můžete upravit." : "Auto-detected CSS selectors. You can edit any field."}</p>
          <div className="training-grid">
            <Field label={cs ? "Karty nabídek · CSS" : "Listing cards · CSS"} value={selectors.cards} onChange={(v) => set("cards", v)} placeholder=".property-card" />
            <Field label={cs ? "Název nabídky · CSS" : "Title · CSS"} value={selectors.title} onChange={(v) => set("title", v)} placeholder="h2 a" />
            <Field label={cs ? "Cena · CSS" : "Price · CSS"} value={selectors.price} onChange={(v) => set("price", v)} placeholder=".price" />
            <Field label={cs ? "Odkaz na detail · CSS" : "Link · CSS"} value={selectors.link} onChange={(v) => set("link", v)} placeholder="a.details" hint={cs ? "Prázdné = karta sama je odkaz" : "Empty = card itself is link"} />
            <Field label={cs ? "Město / Lokalita · CSS" : "City · CSS"} value={selectors.city} onChange={(v) => set("city", v)} placeholder=".location" />
            <Field label={cs ? "Plocha · CSS" : "Area · CSS"} value={selectors.area} onChange={(v) => set("area", v)} placeholder=".area" />
            <Field label={cs ? "Dispozice · CSS" : "Rooms · CSS"} value={selectors.rooms} onChange={(v) => set("rooms", v)} placeholder=".layout" />
            <Field label={cs ? "Obrázek · CSS" : "Image · CSS"} value={selectors.image} onChange={(v) => set("image", v)} placeholder="img" />
            <Field label={cs ? "Popis nabídky · CSS" : "Description · CSS"} value={selectors.description} onChange={(v) => set("description", v)} placeholder="p.desc" />
            <label className="field"><span>{cs ? "Typ nemovitosti" : "Property type"}</span><select value={selectors.propertyType} onChange={(event) => set("propertyType", event.target.value)}><option value="BYT">{cs ? "Byt" : "Apartment"}</option><option value="DUM">{cs ? "Dům" : "House"}</option><option value="POZEMEK">{cs ? "Pozemek" : "Land"}</option></select></label>
            <label className="field"><span>{cs ? "Typ nabídky" : "Offer type"}</span><select value={selectors.offerType} onChange={(event) => set("offerType", event.target.value)}><option value="PRODEJ">{cs ? "Prodej" : "Sale"}</option><option value="PRONAJEM">{cs ? "Pronájem" : "Rent"}</option></select></label>
          </div>

          <div className="training-section-title"><KeyRound size={13} /> {cs ? "Unikátní ID nabídky (serverová logika)" : "Unique Listing ID (Server Logic)"}</div>
          <p className="training-section-help">{cs ? "Logika pro identifikaci stejné nabídky při dalších bězích, aby se nabídky při změnách nezdvojovaly, ale aktualizovaly." : "Logic to identify identical listings across runs to update rather than duplicate."}</p>
          <div className="training-grid">
            <Field label={cs ? "Atribut ID na kartě" : "Card ID Attribute"} value={selectors.idSelector} onChange={(v) => set("idSelector", v)} placeholder="data-id nebo id" hint={cs ? "Např. data-id, data-item-id" : "E.g. data-id, data-item-id"} />
            <Field label={cs ? "Regex vzor ID z URL" : "URL ID Regex Pattern"} value={selectors.idPattern} onChange={(v) => set("idPattern", v)} placeholder="/inzerat/(\d+)" hint={cs ? "Např. [?&]id=(\\d+) nebo /detail/(\\w+)" : "E.g. [?&]id=(\\d+)"} />
          </div>

          <div className="training-section-title"><Download size={13} /> {cs ? "Stránkování a procházení výsledků" : "Pagination & Result Traversal"}</div>
          <p className="training-section-help">{cs ? "Nastavení pro procházení více stránek a filtrování nabídek." : "Settings for traversing multiple pages and filtering."}</p>
          <div className="training-grid">
            <Field label={cs ? "Šablona stránkování URL" : "Pagination URL Pattern"} value={selectors.paginationPattern} onChange={(v) => set("paginationPattern", v)} placeholder="?page={page} nebo &strana={page}" hint={cs ? "Obsahuje parametr {page}" : "Contains {page} placeholder"} />
            <label className="field"><span>{cs ? "Max. počet stránek ke stažení" : "Max pages to crawl"}</span><input type="number" min="1" max="10" value={selectors.maxPages} onChange={(e) => setNum("maxPages", e.target.value)} /></label>
            <Field label={cs ? "Parametr filtru pro město" : "City filter parameter"} value={selectors.cityParam} onChange={(v) => set("cityParam", v)} placeholder="mesto nebo city" />
            <Field label={cs ? "Parametr filtru pro max. cenu" : "Max price parameter"} value={selectors.maxPriceParam} onChange={(v) => set("maxPriceParam", v)} placeholder="cena_do nebo max_price" />
          </div>

          <div className="training-section-title"><ShieldCheck size={13} /> {cs ? "Maskování automatizace & Anti-bot" : "Automation Masking & Anti-bot"}</div>
          <div className="training-grid">
            <label className="field"><span>{cs ? "Profil prohlížeče" : "Browser profile"}</span><select value={selectors.browserProfile} onChange={(event) => set("browserProfile", event.target.value)}><option value="AUTO">{cs ? "Automatická rotace profilů" : "Automatic profile rotation"}</option><option value="CHROME">Google Chrome (Windows)</option><option value="FIREFOX">Mozilla Firefox (Windows)</option><option value="EDGE">Microsoft Edge (Windows)</option><option value="SAFARI">Apple Safari (macOS)</option></select></label>
            <div className="delay-fields">
              <label className="field field-compact"><span>{cs ? "Min. prodleva (s)" : "Min delay (s)"}</span><input type="number" min="1" max="60" value={selectors.minDelay} onChange={(e) => setNum("minDelay", e.target.value)} /></label>
              <label className="field field-compact"><span>{cs ? "Max. váhání (s)" : "Max delay (s)"}</span><input type="number" min="1" max="60" value={selectors.maxDelay} onChange={(e) => setNum("maxDelay", e.target.value)} /></label>
            </div>
          </div>
          <div className="stealth-toggle">
            <label className="checkbox-row"><input type="checkbox" checked={selectors.stealth} onChange={(e) => set("stealth", e.target.checked)} /><span>{cs ? "Maskování automatizace a ochrana proti blokaci (User-Agent, Client Hints, rotace refereru, cookies, simulace váhání)" : "Automation masking and anti-bot evasion (User-Agent, Client Hints, referer rotation, cookies, human hesitation)"}</span></label>
          </div>

          {error && <div className="form-error"><CircleHelp size={15} />{error}</div>}
        </div>
      </div>
    </div>

    <div className="modal-actions training-actions">
      <button className="button button-quiet" onClick={close}>{cs ? "Zavřít" : "Close"}</button>
      <span className="controls-spacer" />
      <button className="button button-secondary" disabled={busy || !selectors.cards} onClick={() => void loadPreview()}>
        <Eye size={14} />
        {busy ? t(language, "loading") : (cs ? "Aktualizovat náhled" : "Refresh Preview")}
      </button>
      <button className="button button-primary" disabled={busy || preview.length === 0} onClick={() => void saveTraining()}>
        {cs ? "Potvrdit a naučit web" : "Confirm and train website"}
        <Check size={15} />
      </button>
    </div>
  </Modal>;
}

function DefinitionsPanel({ language, sources }: { language: Language; sources: Source[] }) {
  type Definition = { id: number; name: string; intervalMinutes: number; sourceIds: number[]; active: boolean; nextRunAt: string };
  const [items, setItems] = useState<Definition[]>([]);
  const [wizardOpen, setWizardOpen] = useState(false);
  const [editing, setEditing] = useState<Definition | null>(null);
  const [error, setError] = useState("");
  const copy = (key: keyof Copy) => t(language, key);
  const trainedSources = sources.filter((source) => source.state === "ACTIVE");
  useEffect(() => { api<typeof items>("admin/job-definitions").then(setItems).catch(() => undefined); }, []);
  async function saveDefinition(definition: { name: string; intervalMinutes: number; sourceIds: number[] }, id?: number) {
    setError("");
    try {
      const saved = await api<Definition>(id ? "admin/job-definitions/" + id : "admin/job-definitions", {
        method: id ? "PUT" : "POST", body: JSON.stringify(definition),
      });
      setItems(id ? items.map((item) => item.id === id ? saved : item) : [saved, ...items]);
      setWizardOpen(false); setEditing(null);
    } catch (cause) { setError((cause as Error).message); }
  }
  async function toggle(item: Definition) {
    try {
      await api("admin/job-definitions/" + item.id + "/active", { method: "PATCH", body: JSON.stringify({ active: !item.active }) });
      setItems(items.map((entry) => entry.id === item.id ? { ...entry, active: !entry.active } : entry));
    } catch (cause) { setError((cause as Error).message); }
  }
  async function remove(item: Definition) {
    if (!window.confirm(language === "cs" ? "Odstranit tuto definici úlohy?" : "Delete this job definition?")) return;
    try {
      await api("admin/job-definitions/" + item.id, { method: "DELETE", body: "{}" });
      setItems(items.filter((entry) => entry.id !== item.id));
    } catch (cause) { setError((cause as Error).message); }
  }
  return <div className="admin-table-wrap">
    <div className="table-toolbar"><span>{items.length} {copy("definitions")}</span><button className="button button-primary button-small" disabled={!trainedSources.length} onClick={() => { setEditing(null); setWizardOpen(true); }}><Plus size={15} />{copy("addDefinition")}</button></div>
    <div className="wizard-helper"><Sparkles size={16} /><span>{copy("crawlerNote")}</span></div>
    {error && <div className="form-error"><CircleHelp size={15} />{error}</div>}
    {items.length === 0 ? <div className="inline-empty"><Clock3 size={18} />{copy("noRuns")}</div> :
      <div className="table-scroll"><table><thead><tr><th>{copy("name")}</th><th>{copy("frequency")}</th><th>{copy("sourcesSelect")}</th><th>{copy("status")}</th><th>{copy("actions")}</th></tr></thead><tbody>{items.map((item) => <tr key={item.id}><td><strong>{item.name}</strong><small className="error-subtitle">{copy("started")}: {dateTime(item.nextRunAt, language)}</small></td><td>{item.intervalMinutes} min</td><td>{item.sourceIds.length}</td><td><StatusBadge state={item.active ? "SUCCEEDED" : "PARTIAL"} language={language} /></td><td><button className="button button-quiet button-small" onClick={() => { setEditing(item); setWizardOpen(true); }}>{language === "cs" ? "Upravit" : "Edit"}</button><button className="button button-quiet button-small" onClick={() => void toggle(item)}>{item.active ? (language === "cs" ? "Pozastavit" : "Pause") : (language === "cs" ? "Aktivovat" : "Activate")}</button><button className="button button-quiet button-small danger-quiet" onClick={() => void remove(item)}>{language === "cs" ? "Smazat" : "Delete"}</button></td></tr>)}</tbody></table></div>}
    {wizardOpen && <DownloadJobWizard language={language} sources={trainedSources} initial={editing} close={() => { setWizardOpen(false); setEditing(null); }} onSave={saveDefinition} />}
  </div>;
}

function DownloadJobWizard({ language, sources, initial, close, onSave }: {
  language: Language;
  sources: Source[];
  initial: { id: number; name: string; intervalMinutes: number; sourceIds: number[] } | null;
  close: () => void;
  onSave: (value: { name: string; intervalMinutes: number; sourceIds: number[] }, id?: number) => Promise<void>;
}) {
  const [step, setStep] = useState(0);
  const [name, setName] = useState(initial?.name || "");
  const [interval, setInterval] = useState(String(initial?.intervalMinutes || 60));
  const [sourceIds, setSourceIds] = useState<number[]>(() => initial?.sourceIds.filter((id) => sources.some((source) => source.id === id)) || sources.map((source) => source.id));
  const [busy, setBusy] = useState(false);
  const cs = language === "cs";
  const labels = cs ? ["Parametry", "Weby", "Potvrzení"] : ["Settings", "Websites", "Review"];
  async function submit() {
    setBusy(true);
    try { await onSave({ name, intervalMinutes: Number(interval), sourceIds }, initial?.id); }
    finally { setBusy(false); }
  }
  return <Modal title={initial ? (cs ? "Upravit stahovací úlohu" : "Edit download job") : t(language, "addDefinition")} close={close}>
    <div className="wizard-progress">{labels.map((label, index) => <div className={step === index ? "active" : step > index ? "done" : ""} key={label}><span>{step > index ? <Check size={12} /> : index + 1}</span><small>{label}</small></div>)}</div>
    <div className="wizard-form">
      {step === 0 && <><Field label={t(language, "name")} value={name} onChange={setName} required /><label className="field"><span>{t(language, "frequencyAdmin")}</span><select value={interval} onChange={(event) => setInterval(event.target.value)}><option value="30">{cs ? "Každých 30 minut" : "Every 30 minutes"}</option><option value="60">{cs ? "Každou hodinu" : "Every hour"}</option><option value="360">{cs ? "Každých 6 hodin" : "Every 6 hours"}</option><option value="1440">{cs ? "Jednou denně" : "Once daily"}</option></select></label></>}
      {step === 1 && <div className="source-options">{sources.map((source) => <label key={source.id} className="source-option"><input type="checkbox" checked={sourceIds.includes(source.id)} onChange={(event) => setSourceIds(event.target.checked ? [...sourceIds, source.id] : sourceIds.filter((id) => id !== source.id))} /><span><Globe2 size={16} /><strong>{source.name}</strong></span><StatusBadge state={source.state === "ACTIVE" ? "SUCCEEDED" : "PARTIAL"} language={language} /></label>)}</div>}
      {step === 2 && <div className="review-card"><div className="review-icon"><Download size={20} /></div><div><h3>{name}</h3><p>{interval} min · {sourceIds.length} {t(language, "sourcesSelect").toLowerCase()}</p><p>{cs ? "Úloha začne běžet po uložení definice." : "The job starts after the definition is saved."}</p></div></div>}
    </div>
    <div className="modal-actions wizard-actions"><button className="button button-quiet" onClick={() => step === 0 ? close() : setStep(step - 1)}>{step === 0 ? t(language, "cancel") : t(language, "back")}</button><span className="controls-spacer" />{step < 2 ? <button className="button button-primary" disabled={step === 0 && !name} onClick={() => setStep(step + 1)}>{t(language, "next")}<ArrowRight size={15} /></button> : <button className="button button-primary" disabled={busy || !sourceIds.length} onClick={() => void submit()}>{busy ? t(language, "loading") : t(language, "save")}<Check size={15} /></button>}</div>
  </Modal>;
}

function UsersPanel({ language }: { language: Language }) {
  const [users, setUsers] = useState<{ id: number; username: string; email: string; role: Role; mfaEnabled: boolean }[]>([]);
  const [username, setUsername] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [notice, setNotice] = useState("");
  const copy = (key: keyof Copy) => t(language, key);
  useEffect(() => { api<typeof users>("admin/users").then(setUsers).catch(() => undefined); }, []);
  async function add(event: React.FormEvent) {
    event.preventDefault(); setNotice("");
    try {
      const user = await api<(typeof users)[number]>("admin/users", { method: "POST", body: JSON.stringify({ username, email, password, role: "USER" }) });
      setUsers([user, ...users]); setUsername(""); setEmail(""); setPassword("");
    } catch (cause) { setNotice((cause as Error).message); }
  }
  return <div className="admin-table-wrap"><form className="user-add-form" onSubmit={(event) => void add(event)}><Field label={copy("username")} value={username} onChange={setUsername} required /><Field label={copy("email")} type="email" value={email} onChange={setEmail} required /><Field label={copy("password")} type="password" value={password} onChange={setPassword} required /><button className="button button-primary button-small"><Plus size={15} />{copy("addUser")}</button></form>
    {notice && <div className="form-error"><CircleHelp size={15} />{notice}</div>}
    {users.length ? <div className="table-scroll"><table><thead><tr><th>{copy("username")}</th><th>{copy("email")}</th><th>{copy("role")}</th><th>MFA</th></tr></thead><tbody>{users.map((user) => <tr key={user.id}><td><strong>{user.username}</strong></td><td>{user.email}</td><td><span className="role-pill">{user.role === "ADMIN" ? copy("adminRole") : copy("userRole")}</span></td><td>{user.mfaEnabled ? <ShieldCheck size={16} className="green-icon" /> : "—"}</td></tr>)}</tbody></table></div> : <div className="inline-empty"><Users size={18} />{copy("noRuns")}</div>}
  </div>;
}

function UserRunsPanel({ language }: { language: Language }) {
  const [runs, setRuns] = useState<Run[]>([]);
  const [selectedRun, setSelectedRun] = useState<Run | null>(null);
  useEffect(() => { api<Run[]>("admin/runs/users").then(setRuns).catch(() => undefined); }, []);
  return <>{runs.length ? <RunTable runs={runs} language={language} onSelect={setSelectedRun} /> : <div className="inline-empty"><Activity size={18} />{t(language, "noRuns")}</div>}{selectedRun && <RunModal run={selectedRun} language={language} close={() => setSelectedRun(null)} />}</>;
}

function RunTable({ runs, language, onSelect }: { runs: Run[]; language: Language; onSelect?: (run: Run) => void }) {
  const copy = (key: keyof Copy) => t(language, key);
  return <div className="panel table-panel"><div className="table-scroll"><table><thead><tr><th>{copy("name")}</th><th>{copy("started")}</th><th>{copy("status")}</th><th>{copy("offers")}</th></tr></thead><tbody>{runs.map((run) => <tr key={run.id} className={onSelect ? "clickable-row" : ""} onClick={() => onSelect?.(run)}><td><strong>{run.name}</strong>{run.requester && <small className="error-subtitle">{copy("requester")}: {run.requester}</small>}{run.error && <small className="error-subtitle">{run.error}</small>}</td><td>{dateTime(run.startedAt, language)}</td><td><StatusBadge state={run.status} language={language} /></td><td>{Object.values(run.counts || {}).reduce((sum, count) => sum + count, 0)}</td></tr>)}</tbody></table></div></div>;
}

function RunModal({ run, language, close }: { run: Run; language: Language; close: () => void }) {
  const [copied, setCopied] = useState(false);
  async function copyError() { await navigator.clipboard.writeText(run.error || ""); setCopied(true); setTimeout(() => setCopied(false), 1800); }
  return <Modal title={run.name} close={close}><div className="run-detail"><div className="detail-row"><span>{t(language, "status")}</span><StatusBadge state={run.status} language={language} /></div><div className="detail-row"><span>{t(language, "started")}</span><strong>{dateTime(run.startedAt, language)}</strong></div>{run.requester && <div className="detail-row"><span>{t(language, "requester")}</span><strong>{run.requester}</strong></div>}{run.recipientEmail && <div className="detail-row"><span>{t(language, "email")}</span><strong>{run.recipientEmail}</strong></div>}{Object.entries(run.filters || {}).map(([key, value]) => <div className="detail-row" key={key}><span>{key === "city" ? t(language, "city") : key === "maxPrice" ? t(language, "maxPrice") : key}</span><strong>{String(value) || "—"}</strong></div>)}{Object.entries(run.counts || {}).map(([source, count]) => <div className="detail-row" key={source}><span>{source}</span><strong>{count} {t(language, "listings")}</strong></div>)}{run.error && <div className="error-detail"><strong>{t(language, "error")}</strong><pre>{run.error}</pre><button className="button button-secondary" onClick={() => void copyError()}><Clipboard size={15} />{copied ? t(language, "copied") : t(language, "copyError")}</button></div>}</div></Modal>;
}

function ListingModal({ listing, previous, next, close, language }: { listing: Listing; previous: () => void; next: () => void; close: () => void; language: Language }) {
  return <Modal title={t(language, "detail")} close={close}>
    <div className="detail-photo" style={listing.imageUrl ? { backgroundImage: "linear-gradient(180deg, transparent 60%, rgba(12,30,24,.42)), url(" + JSON.stringify(listing.imageUrl) + ")" } : undefined}>{!listing.imageUrl && <Building2 size={48} strokeWidth={1.2} />}</div>
    <div className="listing-detail-head"><div><span className="eyebrow">{listing.sourceName}</span><h2>{listing.title}</h2><p>{listing.city}{listing.address ? " · " + listing.address : ""}</p></div><div className="detail-price">{money(listing.price, listing.currency, language)}</div></div>
    <div className="detail-specs"><div><span>{t(language, "area")}</span><strong>{listing.areaM2 ? listing.areaM2 + " m²" : "—"}</strong></div><div><span>{t(language, "rooms")}</span><strong>{listing.rooms || listing.propertyType}</strong></div><div><span>{t(language, "source")}</span><strong>{listing.sourceName}</strong></div><div><span>{t(language, "collected")}</span><strong>{dateTime(listing.fetchedAt, language)}</strong></div></div>
    {listing.description && <p className="listing-description">{listing.description}</p>}
    <div className="modal-actions"><div className="arrow-pair"><button className="icon-button outlined" aria-label="Předchozí nabídka" onClick={previous}><ChevronLeft size={18} /></button><button className="icon-button outlined" aria-label="Další nabídka" onClick={next}><ChevronRight size={18} /></button></div><a className="button button-primary" href={listing.url} target="_blank" rel="noreferrer">{t(language, "openListing")}<ArrowRight size={15} /></a></div>
  </Modal>;
}

function JobWizard({ language, sources, onClose, onSaved }: { language: Language; sources: Source[]; onClose: () => void; onSaved: () => void }) {
  const [step, setStep] = useState(0);
  const [form, setForm] = useState({ name: "", city: "", maxPrice: "", email: "", frequency: "weekly", sourceIds: sources.map((source) => source.id) });
  const [error, setError] = useState("");
  const copy = (key: keyof Copy) => t(language, key);
  async function save() {
    try {
      await api("user/jobs", { method: "POST", body: JSON.stringify({ ...form, active: true }) });
      onSaved();
    } catch (cause) { setError((cause as Error).message); }
  }
  return <Modal title={copy("deliveryTitle")} close={onClose}>
    <div className="wizard-progress">{[copy("chooseFilters"), copy("chooseSources"), copy("delivery"), copy("confirmation")].map((label, index) => <div className={step === index ? "active" : step > index ? "done" : ""} key={label}><span>{step > index ? <Check size={12} /> : index + 1}</span><small>{label}</small></div>)}</div>
    <div className="wizard-form">
      {step === 0 && <><Field label={copy("name")} value={form.name} onChange={(v) => setForm({ ...form, name: v })} placeholder={language === "cs" ? "Byt v Praze do 8 milionů" : "Apartment in Prague under 8M"} /><Field label={copy("city")} value={form.city} onChange={(v) => setForm({ ...form, city: v })} /><Field label={copy("maxPrice")} value={form.maxPrice} onChange={(v) => setForm({ ...form, maxPrice: v })} type="number" /></>}
      {step === 1 && <div className="source-options">{sources.length === 0 ? <p className="muted">{copy("noSources")}</p> : sources.map((source) => <label key={source.id} className="source-option"><input type="checkbox" checked={form.sourceIds.includes(source.id)} onChange={(event) => setForm({ ...form, sourceIds: event.target.checked ? [...form.sourceIds, source.id] : form.sourceIds.filter((id) => id !== source.id) })} /><span><Globe2 size={16} /><strong>{source.name}</strong></span><StatusBadge state="SUCCEEDED" language={language} /></label>)}</div>}
      {step === 2 && <><Field label={copy("email")} type="email" value={form.email} onChange={(v) => setForm({ ...form, email: v })} /><label className="field"><span>{copy("frequency")}</span><select value={form.frequency} onChange={(event) => setForm({ ...form, frequency: event.target.value })}><option value="daily">{copy("daily")}</option><option value="weekly">{copy("weekly")}</option></select></label></>}
      {step === 3 && <div className="review-card"><div className="review-icon"><Bell size={20} /></div><div><h3>{form.name || copy("deliveryTitle")}</h3><p>{form.city || "—"} · {form.maxPrice || copy("anyPrice")} · {form.email || "—"}</p><p>{form.sourceIds.length} {copy("sourcesSelect").toLowerCase()} · {form.frequency === "daily" ? copy("daily") : copy("weekly")}</p></div></div>}
      {error && <div className="form-error"><CircleHelp size={15} />{error}</div>}
    </div>
    <div className="modal-actions wizard-actions"><button className="button button-quiet" onClick={() => step === 0 ? onClose() : setStep(step - 1)}>{step === 0 ? copy("cancel") : copy("back")}</button><span className="controls-spacer" />{step < 3 ? <button className="button button-primary" disabled={step === 0 && !form.name} onClick={() => setStep(step + 1)}>{copy("next")}<ArrowRight size={15} /></button> : <button className="button button-primary" onClick={() => void save()}>{copy("save")}<Check size={15} /></button>}</div>
  </Modal>;
}

function Field({ label, value, onChange, type = "text", placeholder, hint, compact, required, autoComplete, inputMode }: { label: string; value: string; onChange: (value: string) => void; type?: string; placeholder?: string; hint?: string; compact?: boolean; required?: boolean; autoComplete?: string; inputMode?: "numeric" | "text" | "email" | "url" | "search" | "tel" | "none" | "decimal" }) {
  return <label className={"field " + (compact ? "field-compact" : "")}><span>{label}</span><input type={type} value={value} onChange={(event) => onChange(event.target.value)} placeholder={placeholder} required={required} autoComplete={autoComplete} inputMode={inputMode} />{hint && <small className="field-hint">{hint}</small>}</label>;
}

function Modal({ title, children, close, wide }: { title: string; children: React.ReactNode; close: () => void; wide?: boolean }) {
  useEffect(() => { function onKey(event: KeyboardEvent) { if (event.key === "Escape") close(); } window.addEventListener("keydown", onKey); return () => window.removeEventListener("keydown", onKey); }, [close]);
  return <div className="modal-backdrop" onMouseDown={(event) => { if (event.target === event.currentTarget) close(); }}><section className={"modal-card" + (wide ? " modal-wide" : "")} role="dialog" aria-modal="true" aria-label={title}><header className="modal-header"><h2>{title}</h2><button className="icon-button" aria-label="Zavřít" onClick={close}><X size={18} /></button></header><div className="modal-body">{children}</div></section></div>;
}

function StatusBadge({ state, language }: { state: string; language: Language }) {
  const map: Record<string, { label: keyof Copy; className: string }> = {
    RUNNING: { label: "statusRunning", className: "running" }, SUCCEEDED: { label: "statusDone", className: "success" },
    FAILED: { label: "statusFailed", className: "failed" }, PARTIAL: { label: "statusPartial", className: "partial" },
  };
  const item = map[state] || map.PARTIAL;
  return <span className={"status-badge " + item.className}><span />{t(language, item.label)}</span>;
}

function money(value: number | undefined, currency: string, language: Language) {
  if (value === undefined || value === null) return language === "cs" ? "Cena na vyžádání" : "Price on request";
  return new Intl.NumberFormat(language === "cs" ? "cs-CZ" : "en-GB", { style: "currency", currency: currency || "CZK", maximumFractionDigits: 0 }).format(value);
}
function dateTime(value: string, language: Language) {
  if (!value) return "—";
  const date = new Date(value);
  return Number.isNaN(date.valueOf()) ? value : new Intl.DateTimeFormat(language === "cs" ? "cs-CZ" : "en-GB", { dateStyle: "medium", timeStyle: "short" }).format(date);
}

export default App;
