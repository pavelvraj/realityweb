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
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class CrawlerService {
    private static final long DEFAULT_DELAY_MILLIS = 3_000;
    private static final int MAX_RESPONSE_BYTES = 2_000_000;
    private final RuntimeConfigurationVault vault;
    private final String version;
    private final ConcurrentHashMap<String, Long> lastRequests = new ConcurrentHashMap<>();

    public CrawlerService(RuntimeConfigurationVault vault,
                          @Value("${realityweb.version:unknown}") String version) {
        this.vault = vault;
        this.version = version;
    }

    public Diagnostic inspect(String url) {
        URI uri = validatePublicUrl(url);
        RobotsDecision robots = robots(uri);
        if (!robots.allowed()) {
            return new Diagnostic(0, "", false, robots.delaySeconds(), "robots.txt does not allow this URL.");
        }
        try {
            Document document = get(uri.toString(), robots.delaySeconds());
            return new Diagnostic(200, document.title(), true, robots.delaySeconds(),
                    "Page is reachable and robots.txt allows access.");
        } catch (Exception exception) {
            throw safeFailure(exception);
        }
    }

    public List<PreviewListing> preview(String url, ExtractionSelectors selectors) {
        URI uri = validatePublicUrl(url);
        RobotsDecision robots = robots(uri);
        if (!robots.allowed()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "robots.txt does not allow this URL.");
        }
        try {
            Document document = get(uri.toString(), robots.delaySeconds());
            List<Element> cards = selectors.cards() == null || selectors.cards().isBlank()
                    ? List.of(document.body()) : document.select(selectors.cards());
            List<PreviewListing> results = new ArrayList<>();
            for (Element card : cards.stream().limit(20).toList()) {
                String title = selectText(card, selectors.title());
                if (title.isBlank()) continue;
                String price = selectText(card, selectors.price());
                String href = selectAttribute(card, selectors.link(), "href");
                String image = selectAttribute(card, selectors.image(), "src");
                results.add(new PreviewListing(title, selectText(card, selectors.city()),
                        selectText(card, selectors.area()), selectText(card, selectors.rooms()),
                        price, selectText(card, selectors.description()), absolute(uri, href), absolute(uri, image)));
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

    private Document get(String url, int robotsDelaySeconds) throws Exception {
        URI uri = validatePublicUrl(url);
        String hostKey = uri.getScheme() + "://" + uri.getAuthority().toLowerCase(Locale.ROOT);
        long minimumDelay = Math.max(DEFAULT_DELAY_MILLIS, Math.min(30, robotsDelaySeconds) * 1000L);
        long now = System.currentTimeMillis();
        long previous = lastRequests.getOrDefault(hostKey, 0L);
        long wait = previous + minimumDelay - now;
        if (wait > 0) Thread.sleep(wait);
        lastRequests.put(hostKey, System.currentTimeMillis());
        RuntimeConfiguration configuration = vault.read()
                .orElseThrow(() -> new IllegalStateException("RealityWeb is not configured."));
        String userAgent = "RealityWeb/" + version + " (+mailto:" + configuration.adminContactEmail() + ")";
        Connection.Response response = Jsoup.connect(uri.toString())
                .userAgent(userAgent)
                .timeout(10_000)
                .maxBodySize(MAX_RESPONSE_BYTES)
                .followRedirects(false)
                .ignoreHttpErrors(true)
                .execute();
        int status = response.statusCode();
        if (status == 429 || status == 403) {
            throw new CrawlAccessException("Source returned HTTP " + status + ". Collection was stopped.");
        }
        if (status >= 300 && status < 400) {
            throw new CrawlAccessException("Source redirected the request. Confirm the new URL before continuing.");
        }
        if (status < 200 || status >= 300) {
            throw new CrawlAccessException("Source returned HTTP " + status + ".");
        }
        return response.parse();
    }

    private RobotsDecision robots(URI pageUri) {
        URI robotsUri = URI.create(pageUri.getScheme() + "://" + pageUri.getRawAuthority() + "/robots.txt");
        try {
            Connection.Response response = Jsoup.connect(robotsUri.toString())
                    .userAgent("RealityWeb/" + version)
                    .timeout(8_000)
                    .maxBodySize(512_000)
                    .followRedirects(false)
                    .ignoreHttpErrors(true)
                    .execute();
            int status = response.statusCode();
            if (status == 404) return new RobotsDecision(true, 0);
            if (status == 401 || status == 403 || status >= 500 || (status >= 300 && status < 400)) {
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

    private String selectAttribute(Element root, String selector, String attribute) {
        if (selector == null || selector.isBlank()) return "";
        Element element = root.selectFirst(selector);
        return element == null ? "" : element.attr(attribute).trim();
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
                : "Stránku se nepodařilo diagnostikovat. Ověřte její dostupnost a přístup podle robots.txt.";
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private record RobotsDecision(boolean allowed, int delaySeconds) {}
    private static final class RobotGroup {
        private final List<String> agents = new ArrayList<>();
        private final List<String> allow = new ArrayList<>();
        private final List<String> disallow = new ArrayList<>();
        private boolean hasRule;
        private int delay;
    }

    public record ExtractionSelectors(String cards, String title, String price, String link, String city,
                                      String area, String rooms, String description, String image,
                                      String propertyType, String offerType) {}
    public record PreviewListing(String title, String city, String area, String rooms, String price,
                                 String description, String url, String imageUrl) {}
    public record ExtractionResult(List<PreviewListing> listings, Instant checkedAt) {}
    public record Diagnostic(int status, String title, boolean robotsAllowed, int crawlDelaySeconds, String message) {}
    private static final class CrawlAccessException extends Exception {
        CrawlAccessException(String message) { super(message); }
    }
}
