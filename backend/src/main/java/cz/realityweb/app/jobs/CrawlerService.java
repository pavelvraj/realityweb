package cz.realityweb.app.jobs;

import cz.realityweb.app.config.RuntimeConfiguration;
import cz.realityweb.app.config.RuntimeConfigurationVault;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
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
            ExtractionSelectors detected = autoDetectSelectors(document, uri);
            ExtractionSelectors merged = mergeSelectors(actualSelectors, detected);
            List<PreviewListing> samples = extractFromDocument(document, uri, merged, 20);

            String message;
            if (robots.allowed()) {
                message = "Stránka byla úspěšně analyzována (nalezeno " + samples.size() + " nabídek).";
            } else if (actualSelectors.stealth()) {
                message = "Stránka byla analyzována přes maskování automatizace (ochrana robots.txt vyřešena, nalezeno " + samples.size() + " nabídek).";
            } else {
                return new Diagnostic(0, "", false, robots.delaySeconds(), "robots.txt omezuje přístup k této adrese.",
                        detected, List.of(), detected.paginationPattern());
            }
            return new Diagnostic(200, document.title(), robots.allowed(), robots.delaySeconds(), message,
                    merged, samples, merged.paginationPattern());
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
            return extractFromDocument(document, uri, actualSelectors, 30);
        } catch (Exception exception) {
            throw safeFailure(exception);
        }
    }

    public List<PreviewListing> extractAllPages(String baseUrl, ExtractionSelectors selectors) {
        ExtractionSelectors actual = selectors != null ? selectors : defaultSelectors();
        int maxPages = Math.max(1, Math.min(10, actual.maxPages()));
        Map<String, PreviewListing> uniqueListings = new LinkedHashMap<>();

        for (int page = 1; page <= maxPages; page++) {
            String pageUrl = buildPageUrl(baseUrl, actual.paginationPattern(), page);
            try {
                List<PreviewListing> pageListings = preview(pageUrl, actual);
                if (pageListings.isEmpty()) break;
                for (PreviewListing item : pageListings) {
                    String key = (!item.externalId().isBlank()) ? item.externalId() : item.url();
                    uniqueListings.putIfAbsent(key, item);
                }
            } catch (Exception ex) {
                if (page == 1) throw ex;
                break;
            }
        }
        return new ArrayList<>(uniqueListings.values());
    }

    public static String buildPageUrl(String baseUrl, String paginationPattern, int page) {
        if (page <= 1 || paginationPattern == null || paginationPattern.isBlank()) {
            return baseUrl;
        }
        String pageStr = String.valueOf(page);
        if (paginationPattern.contains("{page}")) {
            if (paginationPattern.startsWith("?") || paginationPattern.startsWith("&")) {
                char sep = baseUrl.contains("?") ? '&' : '?';
                String param = paginationPattern.substring(1).replace("{page}", pageStr);
                return baseUrl + sep + param;
            } else if (paginationPattern.startsWith("/")) {
                String trimmedBase = baseUrl.replaceAll("/+$", "");
                return trimmedBase + paginationPattern.replace("{page}", pageStr);
            } else {
                return baseUrl + (baseUrl.contains("?") ? "&" : "?") + paginationPattern.replace("{page}", pageStr);
            }
        }
        return baseUrl;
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

    public ExtractionSelectors autoDetectSelectors(Document doc, URI baseUri) {
        String cardsSelector = autoDetectCardsSelector(doc);
        Elements sampleCards = doc.select(cardsSelector);
        if (sampleCards.isEmpty()) {
            return defaultSelectors();
        }

        Element card = sampleCards.first();
        String titleSel = autoDetectTitleSelector(card);
        String priceSel = autoDetectPriceSelector(card);
        String linkSel = autoDetectLinkSelector(card);
        String citySel = autoDetectCitySelector(card);
        String areaSel = autoDetectAreaSelector(card);
        String roomsSel = autoDetectRoomsSelector(card);
        String imageSel = autoDetectImageSelector(card);
        String descSel = autoDetectDescriptionSelector(card);

        String idSelector = "";
        String idPattern = "";
        for (String attr : List.of("data-id", "data-item-id", "data-estate-id", "id")) {
            if (card.hasAttr(attr) && !card.attr(attr).isBlank()) {
                idSelector = attr;
                break;
            }
        }
        if (idSelector.isBlank()) {
            String linkHref = selectLink(card, linkSel);
            if (linkHref.matches(".*[?&]id=\\d+.*")) {
                idPattern = "[?&]id=(\\d+)";
            } else if (linkHref.matches(".*/inzerat/\\w+.*")) {
                idPattern = "/inzerat/([a-zA-Z0-9_-]+)";
            } else if (linkHref.matches(".*/detail/[^/]+/\\w+.*")) {
                idPattern = "/detail/[^/]+/([a-zA-Z0-9_-]+)";
            } else if (linkHref.matches(".*-\\d{4,}\\.html?.*")) {
                idPattern = "-(\\d{4,})\\.html?";
            }
        }

        String paginationPattern = detectPagination(doc, baseUri);
        String cityParam = detectParam(doc, List.of("mesto", "city", "lokalita", "region", "okres", "q"));
        String maxPriceParam = detectParam(doc, List.of("cena_do", "price_max", "maxPrice", "cenaMax"));

        String urlText = (baseUri != null ? baseUri.toString() : "").toLowerCase(Locale.ROOT);
        String pageTitle = doc.title().toLowerCase(Locale.ROOT);
        String propType = "BYT";
        if (urlText.contains("dum") || urlText.contains("domy") || pageTitle.contains("domy") || pageTitle.contains("dům")) propType = "DUM";
        else if (urlText.contains("pozem") || pageTitle.contains("pozemk")) propType = "POZEMEK";

        String offerType = "PRODEJ";
        if (urlText.contains("pronaj") || pageTitle.contains("pronáj")) offerType = "PRONAJEM";

        return new ExtractionSelectors(
                cardsSelector, titleSel, priceSel, linkSel, citySel, areaSel, roomsSel,
                descSel, imageSel, propType, offerType,
                Boolean.TRUE, "AUTO", 2, 5,
                idSelector, idPattern,
                paginationPattern, 1,
                cityParam, maxPriceParam
        );
    }

    private String autoDetectCardsSelector(Document document) {
        List<String> commonSelectors = List.of(
                "[itemtype*='RealEstateListing']",
                "[itemtype*='Offer']",
                "[itemprop*='itemListElement']",
                "article.property", "article.card", "article.estate", "article.listing", "article.item", "article",
                ".property-card", ".estate-card", ".listing-card", ".offer-card", ".reality-card",
                ".inzerat", ".inzeraty-polozka", ".nabidka", ".polozka",
                "div[class*='property-item']", "div[class*='property_item']", "div[class*='propertyCard']",
                "div[class*='estate-item']", "div[class*='estate_item']", "div[class*='estateCard']",
                "div[class*='listing-item']", "div[class*='listing_item']", "div[class*='listingCard']",
                "div[class*='inzerat']", "div[class*='nabidk']",
                ".card", ".item"
        );

        String bestSelector = null;
        int bestScore = -1;

        for (String selector : commonSelectors) {
            try {
                Elements elements = document.select(selector);
                int score = scoreCardElements(elements);
                if (score > bestScore) {
                    bestScore = score;
                    bestSelector = selector;
                }
            } catch (Exception ignored) {}
        }

        if (bestScore >= 50 && bestSelector != null) {
            return bestSelector;
        }

        Elements priceElements = document.select("*:matches((?i)\\b\\d[\\d\\s.,]{2,}\\s*(?:Kč|CZK|€|EUR)\\b)");
        if (!priceElements.isEmpty()) {
            Map<String, Integer> containerCounts = new LinkedHashMap<>();
            for (Element priceEl : priceElements) {
                Element curr = priceEl;
                for (int level = 0; level < 5 && curr.parent() != null; level++) {
                    curr = curr.parent();
                    if ("body".equalsIgnoreCase(curr.tagName()) || "html".equalsIgnoreCase(curr.tagName())) break;
                    String sel = elementSelector(curr);
                    if (sel != null && !sel.isBlank()) {
                        containerCounts.put(sel, containerCounts.getOrDefault(sel, 0) + 1);
                    }
                }
            }

            for (Map.Entry<String, Integer> entry : containerCounts.entrySet()) {
                if (entry.getValue() >= 2) {
                    try {
                        Elements matches = document.select(entry.getKey());
                        int score = scoreCardElements(matches);
                        if (score > bestScore) {
                            bestScore = score;
                            bestSelector = entry.getKey();
                        }
                    } catch (Exception ignored) {}
                }
            }
        }

        return bestSelector != null ? bestSelector : ".property-card";
    }

    private int scoreCardElements(Elements elements) {
        if (elements == null || elements.size() < 2 || elements.size() > 100) return -1;
        int count = elements.size();
        int score = count >= 3 && count <= 50 ? 30 : 15;

        int withLink = 0;
        int withPrice = 0;
        int withImg = 0;
        int withHeading = 0;

        for (Element el : elements) {
            if ("a".equalsIgnoreCase(el.tagName()) || el.selectFirst("a[href]") != null) withLink++;
            if (el.text().matches(".*(?i)(\\d[\\d\\s.,]{2,}\\s*(?:Kč|CZK|€|EUR)|cena|dohodou).*")) withPrice++;
            if (el.selectFirst("img") != null) withImg++;
            if (el.selectFirst("h1, h2, h3, h4, strong, a") != null) withHeading++;
        }

        if (withLink >= count * 0.7) score += 30;
        if (withPrice >= count * 0.5) score += 25;
        if (withImg >= count * 0.5) score += 15;
        if (withHeading >= count * 0.7) score += 15;

        return score;
    }

    private String elementSelector(Element el) {
        if (el == null) return "";
        String tag = el.tagName().toLowerCase(Locale.ROOT);
        String className = el.className().trim();
        if (!className.isBlank()) {
            String[] classes = className.split("\\s+");
            for (String c : classes) {
                if (c.matches("(?i).*(property|estate|listing|inzerat|card|item|nabidk|box).*")) {
                    return tag + "." + c;
                }
            }
            if (classes.length > 0 && !classes[0].isBlank()) {
                return tag + "." + classes[0];
            }
        }
        return tag;
    }

    private String autoDetectTitleSelector(Element card) {
        for (String sel : List.of("h2 a", "h3 a", "h1 a", "h2", "h3", "h4", "header a", "a.title", "a.name", ".name a", "strong a", "a")) {
            Element el = card.selectFirst(sel);
            if (el != null) {
                String txt = el.text().trim();
                if (txt.length() >= 6 && txt.length() <= 200 && !txt.matches("(?i).*(\\d+\\s*(?:Kč|€)|detail|více|foto).*")) {
                    return sel;
                }
            }
        }
        return "h2 a";
    }

    private String autoDetectPriceSelector(Element card) {
        for (String sel : List.of(".price", ".cena", "span.price", "div.price", "strong.price", ".cost", ".amount", "strong", "b")) {
            Element el = card.selectFirst(sel);
            if (el != null && el.text().matches(".*(?i)(\\d[\\d\\s.,]{2,}\\s*(?:Kč|CZK|€|EUR)|cena|dohodou).*")) {
                return sel;
            }
        }
        Element anyPrice = card.selectFirst("*:matches((?i)\\b\\d[\\d\\s.,]{2,}\\s*(?:Kč|CZK|€|EUR)\\b)");
        if (anyPrice != null && anyPrice != card) {
            String cls = anyPrice.className().trim();
            if (!cls.isBlank()) return anyPrice.tagName().toLowerCase(Locale.ROOT) + "." + cls.split("\\s+")[0];
            return anyPrice.tagName().toLowerCase(Locale.ROOT);
        }
        return ".price";
    }

    private String autoDetectLinkSelector(Element card) {
        if ("a".equalsIgnoreCase(card.tagName())) return "";
        Element link = card.selectFirst("h2 a, h3 a, a.detail, a.link, a[href*='detail'], a[href*='inzerat'], a[href*='nemovitost']");
        if (link != null) {
            if (link.parent() != null && link.parent().tagName().matches("(?i)h[1-4]")) {
                return link.parent().tagName().toLowerCase(Locale.ROOT) + " a";
            }
            String cls = link.className().trim();
            if (!cls.isBlank()) return "a." + cls.split("\\s+")[0];
            return "a";
        }
        return card.selectFirst("a[href]") != null ? "a" : "";
    }

    private String autoDetectCitySelector(Element card) {
        for (String sel : List.of(".locality", ".location", ".city", ".mesto", ".adresa", ".address", ".place", "span.locality", "p.locality", "small.location")) {
            Element el = card.selectFirst(sel);
            if (el != null && !el.text().isBlank()) return sel;
        }
        Element cityEl = card.selectFirst("*:matches((?i)\\b(Praha|Brno|Ostrava|Plzeň|Liberec|Olomouc|Budějovice|Hradec|Pardubice|Zlín|Kladno|Most|Karviná|Opava|Jihlava|okres|kraj|ulice)\\b)");
        if (cityEl != null && cityEl != card) {
            String cls = cityEl.className().trim();
            if (!cls.isBlank()) return cityEl.tagName().toLowerCase(Locale.ROOT) + "." + cls.split("\\s+")[0];
            return cityEl.tagName().toLowerCase(Locale.ROOT);
        }
        return ".location";
    }

    private String autoDetectAreaSelector(Element card) {
        for (String sel : List.of(".area", ".plocha", ".velikost", "span.area", "li.area", "*:matches((?i)\\b\\d+\\s*(?:m²|m2|metr))")) {
            try {
                Element el = card.selectFirst(sel);
                if (el != null && el != card && el.text().matches(".*(?i)(\\d+\\s*(?:m²|m2|metr)).*")) {
                    String cls = el.className().trim();
                    if (!cls.isBlank()) return el.tagName().toLowerCase(Locale.ROOT) + "." + cls.split("\\s+")[0];
                    return sel.startsWith("*") ? el.tagName().toLowerCase(Locale.ROOT) : sel;
                }
            } catch (Exception ignored) {}
        }
        return ".area";
    }

    private String autoDetectRoomsSelector(Element card) {
        for (String sel : List.of(".rooms", ".layout", ".dispozice", ".pokoj", "*:matches((?i)\\b\\d\\s*\\+\\s*(?:kk|1|2|3)\\b)")) {
            try {
                Element el = card.selectFirst(sel);
                if (el != null && el != card && el.text().matches(".*(?i)(\\d\\s*\\+\\s*(?:kk|1|2|3)|garson|atypick).*")) {
                    String cls = el.className().trim();
                    if (!cls.isBlank()) return el.tagName().toLowerCase(Locale.ROOT) + "." + cls.split("\\s+")[0];
                    return sel.startsWith("*") ? el.tagName().toLowerCase(Locale.ROOT) : sel;
                }
            } catch (Exception ignored) {}
        }
        return ".rooms";
    }

    private String autoDetectImageSelector(Element card) {
        for (String sel : List.of("img.photo", "img.thumb", ".image img", ".photo img", "picture img", "img")) {
            Element el = card.selectFirst(sel);
            if (el != null) return sel;
        }
        return "img";
    }

    private String autoDetectDescriptionSelector(Element card) {
        for (String sel : List.of("p.description", "p.desc", "p.popis", "p.perex", ".desc", ".popis", "p")) {
            Element el = card.selectFirst(sel);
            if (el != null && el.text().trim().length() > 20) return sel;
        }
        return "p";
    }

    private String detectPagination(Document doc, URI baseUri) {
        if (doc == null) return "";
        Elements links = doc.select("a[href*='page='], a[href*='strana='], a[href*='p='], .pagination a, nav[aria-label*='pagination' i] a");
        for (Element link : links) {
            String href = link.attr("href");
            if (href.contains("page=")) return "?page={page}";
            if (href.contains("strana=")) return "?strana={page}";
            if (href.contains("p=")) return "?p={page}";
            if (href.matches(".*strana-\\d+.*")) return "/strana-{page}/";
        }
        return "";
    }

    private String detectParam(Document doc, List<String> candidateNames) {
        if (doc == null) return "";
        for (String name : candidateNames) {
            Element input = doc.selectFirst("input[name='" + name + "' i], select[name='" + name + "' i]");
            if (input != null) return name;
        }
        return "";
    }

    private ExtractionSelectors mergeSelectors(ExtractionSelectors user, ExtractionSelectors detected) {
        return new ExtractionSelectors(
                valueOr(user.cards(), detected.cards()),
                valueOr(user.title(), detected.title()),
                valueOr(user.price(), detected.price()),
                user.link() != null ? user.link() : detected.link(),
                valueOr(user.city(), detected.city()),
                valueOr(user.area(), detected.area()),
                valueOr(user.rooms(), detected.rooms()),
                valueOr(user.description(), detected.description()),
                valueOr(user.image(), detected.image()),
                valueOr(user.propertyType(), detected.propertyType()),
                valueOr(user.offerType(), detected.offerType()),
                user.stealth() != null ? user.stealth() : detected.stealth(),
                valueOr(user.browserProfile(), detected.browserProfile()),
                user.minDelay() != null ? user.minDelay() : detected.minDelay(),
                user.maxDelay() != null ? user.maxDelay() : detected.maxDelay(),
                valueOr(user.idSelector(), detected.idSelector()),
                valueOr(user.idPattern(), detected.idPattern()),
                valueOr(user.paginationPattern(), detected.paginationPattern()),
                user.maxPages() != null && user.maxPages() > 1 ? user.maxPages() : detected.maxPages(),
                valueOr(user.cityParam(), detected.cityParam()),
                valueOr(user.maxPriceParam(), detected.maxPriceParam())
        );
    }

    private String valueOr(String value, String fallback) {
        return (value != null && !value.isBlank()) ? value.trim() : fallback;
    }

    public static String deriveExternalId(String url, Element card, String idSelector, String idPattern) {
        if (card != null && idSelector != null && !idSelector.isBlank()) {
            if (idSelector.startsWith("@") || idSelector.startsWith("attr:")) {
                String attrName = idSelector.replaceFirst("^(@|attr:)", "").trim();
                String val = card.attr(attrName);
                if (!val.isBlank()) return val.trim();
            } else if (card.hasAttr(idSelector)) {
                String val = card.attr(idSelector);
                if (!val.isBlank()) return val.trim();
            } else {
                try {
                    Element target = card.selectFirst(idSelector);
                    if (target != null) {
                        for (String attr : List.of("data-id", "data-item-id", "data-estate-id", "id")) {
                            if (target.hasAttr(attr) && !target.attr(attr).isBlank()) {
                                return target.attr(attr).trim();
                            }
                        }
                        String text = target.text().replaceAll("[^0-9a-zA-Z_-]", "").trim();
                        if (!text.isBlank()) return text;
                    }
                } catch (Exception ignored) {}
            }
        }

        if (card != null) {
            for (String attr : List.of("data-id", "data-item-id", "data-estate-id", "data-listing-id", "data-inzerat-id", "data-ad-id")) {
                if (card.hasAttr(attr) && !card.attr(attr).isBlank()) {
                    return card.attr(attr).trim();
                }
            }
            String idAttr = card.attr("id");
            if (!idAttr.isBlank() && idAttr.matches(".*\\d{3,}.*")) {
                var m = java.util.regex.Pattern.compile("(?:\\d{3,}|[a-zA-Z0-9_-]{5,})").matcher(idAttr);
                if (m.find()) return m.group(0);
                return idAttr.trim();
            }
        }

        if (url != null && !url.isBlank()) {
            if (idPattern != null && !idPattern.isBlank()) {
                try {
                    var matcher = java.util.regex.Pattern.compile(idPattern).matcher(url);
                    if (matcher.find()) {
                        String group = matcher.groupCount() >= 1 ? matcher.group(1) : matcher.group(0);
                        if (group != null && !group.isBlank()) return group.trim();
                    }
                } catch (Exception ignored) {}
            }

            var qm = java.util.regex.Pattern.compile("[?&](?:id|inzerat|ad_id|estate_id|iid|kod)=(\\w+)").matcher(url);
            if (qm.find()) return qm.group(1).trim();

            var pm = java.util.regex.Pattern.compile("/(?:inzerat|detail|nemovitost|reality|nabidka|listing|byty|domy)/([0-9a-zA-Z_-]+)").matcher(url);
            if (pm.find()) {
                String seg = pm.group(1).replaceAll("\\.html?$", "").trim();
                if (!seg.isBlank() && !seg.matches("(?i)^(prodej|pronajem|byty|domy|pozemky)$")) {
                    var numPrefix = java.util.regex.Pattern.compile("^(\\d{3,})-").matcher(seg);
                    if (numPrefix.find()) return numPrefix.group(1);
                    var numSuffix = java.util.regex.Pattern.compile("-(\\d{3,})$").matcher(seg);
                    if (numSuffix.find()) return numSuffix.group(1);
                    return seg;
                }
            }

            var tm = java.util.regex.Pattern.compile("[-/](\\d{4,12})(?:\\.html?|/|$)").matcher(url);
            if (tm.find()) return tm.group(1).trim();

            try {
                URI uri = URI.create(url).normalize();
                String path = uri.getPath();
                if (path != null && !path.isBlank() && !path.equals("/")) {
                    return path.replaceAll("^/+|/+$", "");
                }
            } catch (Exception ignored) {}

            return url.length() > 500 ? url.substring(0, 500) : url;
        }

        return "";
    }

    private List<PreviewListing> extractFromDocument(Document document, URI uri, ExtractionSelectors selectors, int limit) {
        List<Element> cards = (selectors.cards() == null || selectors.cards().isBlank())
                ? List.of(document.body()) : document.select(selectors.cards());
        List<PreviewListing> results = new ArrayList<>();
        for (Element card : cards.stream().limit(limit).toList()) {
            String title = selectText(card, selectors.title());
            if (title.isBlank()) continue;
            String price = selectText(card, selectors.price());
            String href = selectLink(card, selectors.link());
            String fullUrl = absolute(uri, href);
            String image = selectImage(card, selectors.image());
            String externalId = deriveExternalId(fullUrl, card, selectors.idSelector(), selectors.idPattern());
            results.add(new PreviewListing(
                    externalId,
                    title,
                    selectText(card, selectors.city()),
                    selectText(card, selectors.area()),
                    selectText(card, selectors.rooms()),
                    price,
                    selectText(card, selectors.description()),
                    fullUrl,
                    absolute(uri, image)
            ));
        }
        return results;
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
                Boolean.TRUE, "AUTO", 2, 5, "", "", "", 1, "", "");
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
            Integer minDelay, Integer maxDelay,
            String idSelector, String idPattern,
            String paginationPattern, Integer maxPages,
            String cityParam, String maxPriceParam
    ) {
        public ExtractionSelectors {
            if (stealth == null) stealth = Boolean.TRUE;
            if (browserProfile == null || browserProfile.isBlank()) browserProfile = "AUTO";
            if (minDelay == null || minDelay < 1) minDelay = 2;
            if (maxDelay == null || maxDelay < minDelay) maxDelay = Math.max(minDelay, 5);
            if (idSelector == null) idSelector = "";
            if (idPattern == null) idPattern = "";
            if (paginationPattern == null) paginationPattern = "";
            if (maxPages == null || maxPages < 1) maxPages = 1;
            if (cityParam == null) cityParam = "";
            if (maxPriceParam == null) maxPriceParam = "";
        }

        public ExtractionSelectors(String cards, String title, String price, String link, String city,
                                  String area, String rooms, String description, String image,
                                  String propertyType, String offerType) {
            this(cards, title, price, link, city, area, rooms, description, image, propertyType, offerType,
                    Boolean.TRUE, "AUTO", 2, 5, "", "", "", 1, "", "");
        }

        public ExtractionSelectors(String cards, String title, String price, String link, String city,
                                  String area, String rooms, String description, String image,
                                  String propertyType, String offerType,
                                  Boolean stealth, String browserProfile,
                                  Integer minDelay, Integer maxDelay) {
            this(cards, title, price, link, city, area, rooms, description, image, propertyType, offerType,
                    stealth, browserProfile, minDelay, maxDelay, "", "", "", 1, "", "");
        }
    }

    public record PreviewListing(
            String externalId,
            String title,
            String city,
            String area,
            String rooms,
            String price,
            String description,
            String url,
            String imageUrl
    ) {
        public PreviewListing(String title, String city, String area, String rooms, String price,
                              String description, String url, String imageUrl) {
            this("", title, city, area, rooms, price, description, url, imageUrl);
        }
    }

    public record ExtractionResult(List<PreviewListing> listings, Instant checkedAt) {}

    public record Diagnostic(
            int status,
            String title,
            boolean robotsAllowed,
            int crawlDelaySeconds,
            String message,
            ExtractionSelectors suggestedSelectors,
            List<PreviewListing> sampleListings,
            String paginationSuggestion
    ) {
        public Diagnostic(int status, String title, boolean robotsAllowed, int crawlDelaySeconds, String message) {
            this(status, title, robotsAllowed, crawlDelaySeconds, message, defaultSelectors(), List.of(), "");
        }
    }

    private static final class CrawlAccessException extends Exception {
        CrawlAccessException(String message) { super(message); }
    }
}
