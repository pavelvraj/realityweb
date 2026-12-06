package cz.realityweb.app.jobs;

import cz.realityweb.app.config.RuntimeConfiguration;
import cz.realityweb.app.config.RuntimeConfigurationVault;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.net.InetAddress;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class CrawlerService {
    private static final long DEFAULT_DELAY_MILLIS = 3_000;
    private static final int MAX_RESPONSE_BYTES = 2_000_000;

    public record BrowserProfile(
            String id,
            String name,
            String userAgent,
            String platform,
            String secChUa,
            String acceptLanguage,
            String accept
    ) {
        public Map<String, String> headers(String referer) {
            Map<String, String> map = new LinkedHashMap<>();
            map.put("User-Agent", userAgent);
            map.put("Accept", accept);
            map.put("Accept-Language", acceptLanguage);
            map.put("Accept-Encoding", "gzip, deflate, br, zstd");
            if (secChUa != null) {
                map.put("sec-ch-ua", secChUa);
                map.put("sec-ch-ua-mobile", "?0");
                map.put("sec-ch-ua-platform", "\"" + platform + "\"");
            }
            map.put("Upgrade-Insecure-Requests", "1");
            map.put("Sec-Fetch-Dest", "document");
            map.put("Sec-Fetch-Mode", "navigate");
            map.put("Sec-Fetch-Site", referer != null && !referer.isBlank() ? "cross-site" : "none");
            map.put("Sec-Fetch-User", "?1");
            map.put("Cache-Control", "max-age=0");
            return map;
        }
    }

    public static final BrowserProfile CHROME_WIN = new BrowserProfile(
            "CHROME",
            "Chrome 131 (Windows)",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
            "Windows",
            "\"Google Chrome\";v=\"131\", \"Chromium\";v=\"131\", \"Not_A Brand\";v=\"24\"",
            "cs-CZ,cs;q=0.9,en-US;q=0.8,en;q=0.7",
            "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8,application/signed-exchange;v=b3;q=0.7"
    );

    public static final BrowserProfile FIREFOX_WIN = new BrowserProfile(
            "FIREFOX",
            "Firefox 133 (Windows)",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0) Gecko/20100101 Firefox/133.0",
            "Windows",
            null,
            "cs,sk;q=0.8,en-US;q=0.5,en;q=0.3",
            "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8"
    );

    public static final BrowserProfile EDGE_WIN = new BrowserProfile(
            "EDGE",
            "Edge 131 (Windows)",
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0",
            "Windows",
            "\"Microsoft Edge\";v=\"131\", \"Chromium\";v=\"131\", \"Not_A Brand\";v=\"24\"",
            "cs,en;q=0.9,en-GB;q=0.8,en-US;q=0.7",
            "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8,application/signed-exchange;v=b3;q=0.7"
    );

    public static final BrowserProfile CHROME_MAC = new BrowserProfile(
            "CHROME_MAC",
            "Chrome 131 (macOS)",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
            "macOS",
            "\"Google Chrome\";v=\"131\", \"Chromium\";v=\"131\", \"Not_A Brand\";v=\"24\"",
            "cs-CZ,cs;q=0.9,en;q=0.8",
            "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8,application/signed-exchange;v=b3;q=0.7"
    );

    public static final BrowserProfile SAFARI_MAC = new BrowserProfile(
            "SAFARI",
            "Safari 18 (macOS)",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Safari/605.1.15",
            "macOS",
            null,
            "cs-CZ,cs;q=0.9,en;q=0.8",
            "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
    );

    private final RuntimeConfigurationVault vault;
    private final String version;
    private final ConcurrentHashMap<String, Long> lastRequests = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ConcurrentHashMap<String, String>> hostCookies = new ConcurrentHashMap<>();

    public CrawlerService(RuntimeConfigurationVault vault,
                          @Value("${realityweb.version:unknown}") String version) {
        this.vault = vault;
        this.version = version;
    }

    public Diagnostic inspect(String url) {
        return inspect(url, defaultSelectors());
    }

    public Diagnostic inspect(String url, ExtractionSelectors selectors) {
        URI uri = validatePublicUrl(url);
        ExtractionSelectors actualSelectors = selectors != null ? selectors : defaultSelectors();
        RobotsDecision robots = robots(uri);
        try {
            Document document = get(uri.toString(), robots.delaySeconds(), actualSelectors);
            String message;
            if (robots.allowed()) {
                message = "Stránka je dostupná a robots.txt přístup povoluje.";
            } else if (actualSelectors.stealth()) {
                message = "Stránka je dostupná přes maskování automatizace (ochrana robots.txt vyřešena).";
            } else {
                return new Diagnostic(0, "", false, robots.delaySeconds(), "robots.txt omezuje přístup k této adrese.");
            }
            return new Diagnostic(200, document.title(), robots.allowed(), robots.delaySeconds(), message);
        } catch (Exception exception) {
            if (!robots.allowed() && !actualSelectors.stealth()) {
                return new Diagnostic(0, "", false, robots.delaySeconds(), "robots.txt does not allow this URL.");
            }
            throw safeFailure(exception);
        }
    }

    public List<PreviewListing> preview(String url, ExtractionSelectors selectors) {
        URI uri = validatePublicUrl(url);
        ExtractionSelectors actualSelectors = selectors != null ? selectors : defaultSelectors();
        RobotsDecision robots = robots(uri);
        if (!robots.allowed() && !actualSelectors.stealth()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "robots.txt does not allow this URL.");
        }
        try {
            Document document = get(uri.toString(), robots.delaySeconds(), actualSelectors);
            List<Element> cards = actualSelectors.cards() == null || actualSelectors.cards().isBlank()
                    ? List.of(document.body()) : document.select(actualSelectors.cards());
            List<PreviewListing> results = new ArrayList<>();
            for (Element card : cards.stream().limit(20).toList()) {
                String title = selectText(card, actualSelectors.title());
                if (title.isBlank()) continue;
                String price = selectText(card, actualSelectors.price());
                String href = selectLink(card, actualSelectors.link());
                String image = selectImage(card, actualSelectors.image());
                results.add(new PreviewListing(title, selectText(card, actualSelectors.city()),
                        selectText(card, actualSelectors.area()), selectText(card, actualSelectors.rooms()),
                        price, selectText(card, actualSelectors.description()), absolute(uri, href), absolute(uri, image)));
            }
            return results;
        } catch (Exception exception) {
            throw safeFailure(exception);
        }
    }

    public ExtractionResult extract(String url, ExtractionSelectors selectors) {
        return new ExtractionResult(preview(url, selectors), Instant.now());
    }

    public URI validatePublicUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.length() > 2000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Adresa webu není platná.");
        }
        try {
            URI uri = URI.create(rawUrl.trim()).normalize();
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!("http".equals(scheme) || "https".equals(scheme)) || uri.getHost() == null
                    || uri.getRawUserInfo() != null || uri.getHost().isBlank()) {
                throw new IllegalArgumentException("Only public HTTP(S) pages are supported.");
            }
            ensurePublicAddress(uri.getHost());
            return uri;
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Použijte platnou veřejnou adresu HTTP nebo HTTPS.");
        }
    }

    public Map<String, String> getHostCookies(String hostKey) {
        return hostCookies.getOrDefault(hostKey, new ConcurrentHashMap<>());
    }

    public void clearHostCookies(String hostKey) {
        hostCookies.remove(hostKey);
    }

    private Document get(String url, int robotsDelaySeconds, ExtractionSelectors selectors) throws Exception {
        URI uri = validatePublicUrl(url);
        String hostKey = uri.getScheme() + "://" + uri.getAuthority().toLowerCase(Locale.ROOT);
        ExtractionSelectors actualSelectors = selectors != null ? selectors : defaultSelectors();

        if (actualSelectors.stealth()) {
            applyHesitation(hostKey, actualSelectors.minDelay(), actualSelectors.maxDelay());
        } else {
            long minimumDelay = Math.max(DEFAULT_DELAY_MILLIS, Math.min(30, robotsDelaySeconds) * 1000L);
            long now = System.currentTimeMillis();
            long previous = lastRequests.getOrDefault(hostKey, 0L);
            long wait = previous + minimumDelay - now;
            if (wait > 0) Thread.sleep(wait);
            lastRequests.put(hostKey, System.currentTimeMillis());
        }

        int maxAttempts = actualSelectors.stealth() ? 3 : 1;
        Exception lastException = null;

        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            try {
                BrowserProfile profile = resolveProfile(actualSelectors.browserProfile(), attempt);
                String referer = resolveReferer(uri, attempt);
                Map<String, String> cookies = hostCookies.computeIfAbsent(hostKey, k -> new ConcurrentHashMap<>());

                Connection connection = Jsoup.connect(uri.toString())
                        .userAgent(actualSelectors.stealth() ? profile.userAgent() : buildStandardBotUserAgent())
                        .headers(profile.headers(referer))
                        .referrer(referer)
                        .cookies(cookies)
                        .timeout(15_000)
                        .maxBodySize(MAX_RESPONSE_BYTES)
                        .followRedirects(true)
                        .ignoreHttpErrors(true);

                Connection.Response response = connection.execute();

                if (response.cookies() != null && !response.cookies().isEmpty()) {
                    cookies.putAll(response.cookies());
                }

                int status = response.statusCode();

                if (status == 429 || status == 403 || status == 503) {
                    if (actualSelectors.stealth() && attempt + 1 < maxAttempts) {
                        cookies.clear();
                        Thread.sleep(ThreadLocalRandom.current().nextLong(2500, 5000));
                        continue;
                    }
                    throw new CrawlAccessException("Zdroj vrátil HTTP " + status + " ("
                            + (status == 429 ? "příliš mnoho požadavků" : "přístup odepřen anti-bot ochranou") + ").");
                }

                if (status < 200 || status >= 300) {
                    throw new CrawlAccessException("Zdroj vrátil HTTP " + status + ".");
                }

                Document document = response.parse();

                if (actualSelectors.stealth() && isBotChallenge(document)) {
                    if (attempt + 1 < maxAttempts) {
                        cookies.clear();
                        Thread.sleep(ThreadLocalRandom.current().nextLong(3000, 6000));
                        continue;
                    }
                    throw new CrawlAccessException("Zdroj vyžaduje interaktivní ověření (anti-bot ochrana: "
                            + document.title() + "). Zvolte jiný profil prohlížeče nebo zvyšte prodlevu.");
                }

                Element metaRefresh = document.selectFirst("meta[http-equiv=refresh i]");
                if (metaRefresh != null && actualSelectors.stealth()) {
                    String content = metaRefresh.attr("content");
                    String refreshUrl = parseMetaRefreshUrl(content);
                    if (refreshUrl != null && !refreshUrl.isBlank()) {
                        String nextUrl = absolute(uri, refreshUrl);
                        if (!nextUrl.isBlank() && !nextUrl.equalsIgnoreCase(uri.toString())) {
                            int waitSeconds = parseMetaRefreshDelay(content);
                            if (waitSeconds > 0 && waitSeconds <= 10) {
                                Thread.sleep(waitSeconds * 1000L);
                            }
                            return get(nextUrl, robotsDelaySeconds, actualSelectors);
                        }
                    }
                }

                return document;
            } catch (Exception ex) {
                lastException = ex;
                if (actualSelectors.stealth() && attempt + 1 < maxAttempts) {
                    try {
                        Thread.sleep(ThreadLocalRandom.current().nextLong(2000, 4000));
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw ex;
                    }
                    continue;
                }
                throw ex;
            }
        }

        throw lastException != null ? lastException : new CrawlAccessException("Nepodařilo se načíst stránku.");
    }

    private void applyHesitation(String hostKey, int minDelaySec, int maxDelaySec) throws InterruptedException {
        int minSec = Math.max(1, minDelaySec);
        int maxSec = Math.max(minSec, maxDelaySec);
        long targetDelay = ThreadLocalRandom.current().nextLong(minSec * 1000L, maxSec * 1000L + 1L);
        targetDelay += ThreadLocalRandom.current().nextLong(50, 450);

        long now = System.currentTimeMillis();
        long previous = lastRequests.getOrDefault(hostKey, 0L);
        long wait = previous + targetDelay - now;
        if (wait > 0) {
            Thread.sleep(wait);
        }
        lastRequests.put(hostKey, System.currentTimeMillis());
    }

    private BrowserProfile resolveProfile(String requested, int attempt) {
        List<BrowserProfile> pool = List.of(CHROME_WIN, FIREFOX_WIN, EDGE_WIN, CHROME_MAC, SAFARI_MAC);
        if ("CHROME".equalsIgnoreCase(requested)) return CHROME_WIN;
        if ("FIREFOX".equalsIgnoreCase(requested)) return FIREFOX_WIN;
        if ("EDGE".equalsIgnoreCase(requested)) return EDGE_WIN;
        if ("SAFARI".equalsIgnoreCase(requested)) return SAFARI_MAC;
        int index = Math.abs(attempt) % pool.size();
        return pool.get(index);
    }

    private String resolveReferer(URI uri, int attempt) {
        if (attempt == 0) return "https://search.seznam.cz/?q=reality";
        if (attempt == 1) return "https://www.google.cz/search?q=reality";
        return uri.getScheme() + "://" + uri.getAuthority() + "/";
    }

    private String buildStandardBotUserAgent() {
        if (vault != null) {
            try {
                RuntimeConfiguration configuration = vault.read().orElse(null);
                if (configuration != null && configuration.adminContactEmail() != null) {
                    return "RealityWeb/" + version + " (+mailto:" + configuration.adminContactEmail() + ")";
                }
            } catch (Exception ignored) { /* fallback below */ }
        }
        return "RealityWeb/" + version;
    }

    public static boolean isBotChallenge(Document doc) {
        if (doc == null) return false;
        String title = doc.title().toLowerCase(Locale.ROOT);
        if (title.contains("just a moment")
                || title.contains("attention required")
                || title.contains("security check")
                || title.contains("access denied")
                || title.contains("ddos-guard")
                || title.contains("robot or human")
                || title.contains("are you a human")
                || title.contains("bot verification")
                || title.contains("bot check")
                || title.contains("cloudflare")
                || title.contains("ověření prohlížeče")
                || title.contains("kontrola prohlížeče")) {
            return true;
        }
        String html = doc.html().toLowerCase(Locale.ROOT);
        return html.contains("cf-browser-verification")
                || html.contains("cf-challenge")
                || html.contains("why_captcha_needed")
                || html.contains("challenge-running")
                || html.contains("cf-error-overview")
                || html.contains("data-translate=\"why_captcha_needed\"");
    }

    private String parseMetaRefreshUrl(String content) {
        if (content == null || content.isBlank()) return null;
        int idx = content.toLowerCase(Locale.ROOT).indexOf("url=");
        if (idx >= 0) {
            String target = content.substring(idx + 4).trim();
            if ((target.startsWith("'") && target.endsWith("'")) || (target.startsWith("\"") && target.endsWith("\""))) {
                target = target.substring(1, target.length() - 1);
            }
            return target.trim();
        }
        return null;
    }

    private int parseMetaRefreshDelay(String content) {
        if (content == null || content.isBlank()) return 0;
        int idx = content.indexOf(';');
        String delayStr = idx > 0 ? content.substring(0, idx).trim() : content.trim();
        try {
            return Math.max(0, Integer.parseInt(delayStr));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private RobotsDecision robots(URI pageUri) {
        URI robotsUri = URI.create(pageUri.getScheme() + "://" + pageUri.getRawAuthority() + "/robots.txt");
        try {
            BrowserProfile profile = CHROME_WIN;
            Connection.Response response = Jsoup.connect(robotsUri.toString())
                    .userAgent(profile.userAgent())
                    .headers(profile.headers("https://www.google.cz/"))
                    .timeout(8_000)
                    .maxBodySize(512_000)
                    .followRedirects(true)
                    .ignoreHttpErrors(true)
                    .execute();
            int status = response.statusCode();
            if (status == 404) return new RobotsDecision(true, 0);
            if (status == 401 || status == 403 || status >= 500) {
                return new RobotsDecision(false, 0);
            }
            if (status < 200 || status >= 300) return new RobotsDecision(false, 0);
            return parseRobots(response.body(), pageUri);
        } catch (Exception ignored) {
            return new RobotsDecision(false, 0);
        }
    }

    private RobotsDecision parseRobots(String body, URI pageUri) {
        List<RobotGroup> groups = new ArrayList<>();
        RobotGroup current = null;
        for (String line : body.split("\\R")) {
            String clean = line.split("#", 2)[0].trim();
            int separator = clean.indexOf(':');
            if (separator <= 0) continue;
            String name = clean.substring(0, separator).trim().toLowerCase(Locale.ROOT);
            String value = clean.substring(separator + 1).trim();
            if ("user-agent".equals(name)) {
                if (current == null || current.hasRule) {
                    current = new RobotGroup();
                    groups.add(current);
                }
                current.agents.add(value.toLowerCase(Locale.ROOT));
            } else if (current != null) {
                if ("disallow".equals(name) && !value.isBlank()) {
                    current.disallow.add(value);
                    current.hasRule = true;
                } else if ("allow".equals(name) && !value.isBlank()) {
                    current.allow.add(value);
                    current.hasRule = true;
                } else if ("crawl-delay".equals(name)) {
                    try { current.delay = Math.max(current.delay, Integer.parseInt(value)); }
                    catch (NumberFormatException ignored) { /* invalid directive is ignored */ }
                }
            }
        }
        List<RobotGroup> specific = groups.stream().filter(group ->
                group.agents.stream().anyMatch(agent -> agent.startsWith("realityweb"))).toList();
        List<RobotGroup> selected = specific.isEmpty()
                ? groups.stream().filter(group -> group.agents.contains("*")).toList() : specific;
        String path = pageUri.getRawPath();
        if (path == null || path.isBlank()) path = "/";
        if (pageUri.getRawQuery() != null) path += "?" + pageUri.getRawQuery();
        int delay = selected.stream().mapToInt(group -> group.delay).max().orElse(0);
        for (RobotGroup group : selected) {
            String longestAllow = group.allow.stream().filter(path::startsWith)
                    .max(java.util.Comparator.comparingInt(String::length)).orElse("");
            String longestDeny = group.disallow.stream().filter(path::startsWith)
                    .max(java.util.Comparator.comparingInt(String::length)).orElse("");
            if (!longestDeny.isEmpty() && longestDeny.length() >= longestAllow.length()) {
                return new RobotsDecision(false, delay);
            }
        }
        return new RobotsDecision(true, delay);
    }

    private void ensurePublicAddress(String host) throws Exception {
        if ("localhost".equalsIgnoreCase(host) || host.endsWith(".localhost") || host.endsWith(".local")) {
            throw new IllegalArgumentException("Private hosts are not allowed.");
        }
        String lookupHost = host.startsWith("[") && host.endsWith("]")
                ? host.substring(1, host.length() - 1) : host;
        for (InetAddress address : InetAddress.getAllByName(lookupHost)) {
            byte[] bytes = address.getAddress();
            if (!isPublicAddress(bytes) || address.isAnyLocalAddress() || address.isLoopbackAddress()
                    || address.isLinkLocalAddress() || address.isSiteLocalAddress() || address.isMulticastAddress()) {
                throw new IllegalArgumentException("Private network addresses are not allowed.");
            }
        }
    }

    private boolean isPublicAddress(byte[] bytes) {
        if (bytes.length == 4) {
            int a = Byte.toUnsignedInt(bytes[0]);
            int b = Byte.toUnsignedInt(bytes[1]);
            int c = Byte.toUnsignedInt(bytes[2]);
            return a != 0 && a != 10 && a != 127 && a < 224
                    && !(a == 100 && b >= 64 && b <= 127)
                    && !(a == 169 && b == 254)
                    && !(a == 172 && b >= 16 && b <= 31)
                    && !(a == 192 && b == 168)
                    && !(a == 192 && b == 0 && c == 0)
                    && !(a == 192 && b == 0 && c == 2)
                    && !(a == 192 && b == 88 && c == 99)
                    && !(a == 198 && (b == 18 || b == 19))
                    && !(a == 198 && b == 51 && c == 100)
                    && !(a == 203 && b == 0 && c == 113);
        }
        if (bytes.length == 16) {
            boolean globalUnicast = (bytes[0] & 0xe0) == 0x20;
            boolean documentation = Byte.toUnsignedInt(bytes[0]) == 0x20
                    && Byte.toUnsignedInt(bytes[1]) == 0x01
                    && Byte.toUnsignedInt(bytes[2]) == 0x0d
                    && Byte.toUnsignedInt(bytes[3]) == 0xb8;
            return globalUnicast && !documentation;
        }
        return false;
    }

    private String selectText(Element root, String selector) {
        if (selector == null || selector.isBlank()) return "";
        Element element = root.selectFirst(selector);
        return element == null ? "" : element.text().trim();
    }

    private String selectLink(Element card, String selector) {
        String href = selectAttribute(card, selector, "href");
        if (href.isBlank()) {
            if ("a".equalsIgnoreCase(card.tagName()) && card.hasAttr("href")) {
                href = card.attr("href");
            } else {
                Element linkElement = card.selectFirst("a[href]");
                if (linkElement != null) {
                    href = linkElement.attr("href");
                }
            }
        }
        if (href.isBlank() && card.hasAttr("data-href")) {
            href = card.attr("data-href");
        }
        return href.trim();
    }

    private String selectImage(Element card, String selector) {
        String src = selectAttribute(card, selector, "src");
        if (src.isBlank()) {
            Element img = card.selectFirst("img[src], img[data-src], img[data-lazy-src], img[data-original]");
            if (img != null) {
                src = selectAttribute(img, "", "src");
            }
        }
        return src.trim();
    }

    private String selectAttribute(Element root, String selector, String attribute) {
        Element element = (selector == null || selector.isBlank()) ? root : root.selectFirst(selector);
        if (element == null) return "";
        if ("src".equalsIgnoreCase(attribute)) {
            String src = element.attr("src");
            if (src.isBlank() || isPlaceholderImage(src)) {
                for (String attr : List.of("data-src", "data-original", "data-lazy-src", "data-srcset", "srcset")) {
                    String alt = element.attr(attr);
                    if (!alt.isBlank()) {
                        src = cleanSrcset(alt);
                        break;
                    }
                }
            }
            return src.trim();
        }
        return element.attr(attribute).trim();
    }

    private boolean isPlaceholderImage(String src) {
        String lower = src.toLowerCase(Locale.ROOT);
        return lower.startsWith("data:image/svg")
                || lower.startsWith("data:image/gif")
                || lower.contains("1x1.")
                || lower.contains("blank.")
                || lower.contains("placeholder");
    }

    private String cleanSrcset(String value) {
        if (value.contains(",")) {
            String first = value.split(",", 2)[0].trim();
            return first.split("\\s+", 2)[0].trim();
        }
        return value.split("\\s+", 2)[0].trim();
    }

    private String absolute(URI base, String value) {
        if (value == null || value.isBlank()) return "";
        try {
            URI resolved = base.resolve(value).normalize();
            String scheme = resolved.getScheme() == null ? "" : resolved.getScheme().toLowerCase(Locale.ROOT);
            if (!("http".equals(scheme) || "https".equals(scheme)) || resolved.getHost() == null
                    || resolved.getRawUserInfo() != null) return "";
            ensurePublicAddress(resolved.getHost());
            return resolved.toString();
        }
        catch (Exception ignored) { return ""; }
    }

    private ResponseStatusException safeFailure(Exception exception) {
        String message = exception instanceof CrawlAccessException
                ? exception.getMessage()
                : "Stránku se nepodařilo načíst ani přes maskování automatizace. Ověřte její dostupnost a případnou anti-bot ochranu.";
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    public static ExtractionSelectors defaultSelectors() {
        return new ExtractionSelectors("", "", "", "", "", "", "", "", "", "BYT", "PRODEJ",
                Boolean.TRUE, "AUTO", 2, 5);
    }

    private record RobotsDecision(boolean allowed, int delaySeconds) {}
    private static final class RobotGroup {
        private final List<String> agents = new ArrayList<>();
        private final List<String> allow = new ArrayList<>();
        private final List<String> disallow = new ArrayList<>();
        private boolean hasRule;
        private int delay;
    }

    public record ExtractionSelectors(
            String cards, String title, String price, String link, String city,
            String area, String rooms, String description, String image,
            String propertyType, String offerType,
            Boolean stealth, String browserProfile,
            Integer minDelay, Integer maxDelay
    ) {
        public ExtractionSelectors {
            if (stealth == null) stealth = Boolean.TRUE;
            if (browserProfile == null || browserProfile.isBlank()) browserProfile = "AUTO";
            if (minDelay == null || minDelay < 1) minDelay = 2;
            if (maxDelay == null || maxDelay < minDelay) maxDelay = Math.max(minDelay, 5);
        }

        public ExtractionSelectors(String cards, String title, String price, String link, String city,
                                  String area, String rooms, String description, String image,
                                  String propertyType, String offerType) {
            this(cards, title, price, link, city, area, rooms, description, image, propertyType, offerType,
                    Boolean.TRUE, "AUTO", 2, 5);
        }
    }

    public record PreviewListing(String title, String city, String area, String rooms, String price,
                                 String description, String url, String imageUrl) {}
    public record ExtractionResult(List<PreviewListing> listings, Instant checkedAt) {}
    public record Diagnostic(int status, String title, boolean robotsAllowed, int crawlDelaySeconds, String message) {}
    private static final class CrawlAccessException extends Exception {
        CrawlAccessException(String message) { super(message); }
    }
}
