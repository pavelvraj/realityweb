package cz.realityweb.app;

import cz.realityweb.app.jobs.CrawlerService;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrawlerServiceUrlTest {
    private final CrawlerService crawler = new CrawlerService(null, "test");

    @Test
    void rejectsLoopbackAndPrivateTargets() {
        assertThrows(ResponseStatusException.class, () -> crawler.validatePublicUrl("http://127.0.0.1/"));
        assertThrows(ResponseStatusException.class, () -> crawler.validatePublicUrl("http://100.100.100.200/"));
        assertThrows(ResponseStatusException.class, () -> crawler.validatePublicUrl("http://[fd00::1]/"));
    }

    @Test
    void acceptsOnlyHttpSchemesWithoutEmbeddedCredentials() {
        assertThrows(ResponseStatusException.class, () -> crawler.validatePublicUrl("file:///etc/passwd"));
        assertThrows(ResponseStatusException.class, () -> crawler.validatePublicUrl("https://user:pass@example.com/"));
    }

    @Test
    void defaultSelectorsHaveStealthAutomationEnabled() {
        CrawlerService.ExtractionSelectors selectors = CrawlerService.defaultSelectors();
        assertTrue(selectors.stealth());
        assertEquals("AUTO", selectors.browserProfile());
        assertEquals(2, selectors.minDelay());
        assertEquals(5, selectors.maxDelay());

        CrawlerService.ExtractionSelectors legacy = new CrawlerService.ExtractionSelectors(
                ".card", "h2", ".price", "a", "Praha", "80m2", "3+kk", "desc", "img", "BYT", "PRODEJ"
        );
        assertTrue(legacy.stealth());
        assertEquals("AUTO", legacy.browserProfile());
        assertEquals(2, legacy.minDelay());
        assertEquals(5, legacy.maxDelay());
    }

    @Test
    void browserProfilesProvideStealthHeaders() {
        Map<String, String> chromeHeaders = CrawlerService.CHROME_WIN.headers("https://search.seznam.cz/");
        assertNotNull(chromeHeaders.get("User-Agent"));
        assertTrue(chromeHeaders.get("User-Agent").contains("Chrome/131"));
        assertNotNull(chromeHeaders.get("sec-ch-ua"));
        assertEquals("\"Windows\"", chromeHeaders.get("sec-ch-ua-platform"));
        assertEquals("cross-site", chromeHeaders.get("Sec-Fetch-Site"));
        assertTrue(chromeHeaders.get("Accept-Language").contains("cs"));

        Map<String, String> firefoxHeaders = CrawlerService.FIREFOX_WIN.headers(null);
        assertTrue(firefoxHeaders.get("User-Agent").contains("Firefox/133"));
        assertEquals("none", firefoxHeaders.get("Sec-Fetch-Site"));
    }

    @Test
    void detectsAntiBotChallengeSignatures() {
        Document challengeDoc = Jsoup.parse("<html><head><title>Just a moment...</title></head><body><div class=\"cf-browser-verification\">Verifying</div></body></html>");
        assertTrue(CrawlerService.isBotChallenge(challengeDoc));

        Document regularDoc = Jsoup.parse("<html><head><title>Prodej bytu 3+kk, Praha</title></head><body><div class=\"property-card\"><h1>Byt</h1></div></body></html>");
        assertFalse(CrawlerService.isBotChallenge(regularDoc));
    }

    @Test
    void autoDetectsSelectorsFromRealEstateHtml() {
        String html = """
                <html>
                <head><title>Prodej bytů Praha - Reality Portál</title></head>
                <body>
                  <div class="results-list">
                    <div class="property-card" data-id="109283">
                      <h2><a href="/inzerat/109283-prodej-bytu-3kk-praha" class="title">Prodej bytu 3+kk 78 m²</a></h2>
                      <span class="price">6 500 000 Kč</span>
                      <span class="locality">Praha 4 - Nusle</span>
                      <span class="area">78 m²</span>
                      <span class="rooms">3+kk</span>
                      <img src="/img/109283.jpg" class="photo" alt="Foto bytu" />
                      <p class="description">Krásný slunný byt po kompletní rekonstrukci s lodžií.</p>
                    </div>
                    <div class="property-card" data-id="109284">
                      <h2><a href="/inzerat/109284-prodej-bytu-2kk-praha" class="title">Prodej bytu 2+kk 52 m²</a></h2>
                      <span class="price">4 800 000 Kč</span>
                      <span class="locality">Praha 10 - Vršovice</span>
                      <span class="area">52 m²</span>
                      <span class="rooms">2+kk</span>
                      <img src="/img/109284.jpg" class="photo" alt="Foto bytu" />
                      <p class="description">Útulný byt ve 3. patře cihlového domu.</p>
                    </div>
                  </div>
                  <div class="pagination">
                    <a href="/reality?page=2">Další</a>
                  </div>
                </body>
                </html>
                """;
        Document doc = Jsoup.parse(html, "https://reality.example.com/byty-praha");
        CrawlerService.ExtractionSelectors detected = crawler.autoDetectSelectors(doc, java.net.URI.create("https://reality.example.com/byty-praha"));

        assertEquals(".property-card", detected.cards());
        assertTrue(detected.title().contains("h2") || detected.title().contains("title"));
        assertTrue(detected.price().contains("price"));
        assertEquals("data-id", detected.idSelector());
        assertEquals("?page={page}", detected.paginationPattern());
        assertEquals("BYT", detected.propertyType());
        assertEquals("PRODEJ", detected.offerType());
    }

    @Test
    void derivesServerUniqueIdFromAttributesAndUrlPatterns() {
        // From card attribute
        var card = Jsoup.parse("<div class=\"card\" data-id=\"EST-98721\"><a href=\"/detail/random-slug\">Link</a></div>").selectFirst(".card");
        assertEquals("EST-98721", CrawlerService.deriveExternalId("https://example.com/detail/random-slug", card, "data-id", ""));

        // From query parameter id=12345
        assertEquals("12345", CrawlerService.deriveExternalId("https://example.com/inzerce?id=12345&utm_source=fb", null, "", ""));

        // From inzerat path segment
        assertEquals("78910", CrawlerService.deriveExternalId("https://example.com/inzerat/78910-prodej-bytu", null, "", ""));

        // From trailing numeric ID before .html
        assertEquals("456789", CrawlerService.deriveExternalId("https://example.com/nemovitosti/dum-praha-456789.html", null, "", ""));
    }

    @Test
    void buildsMultiPageUrlsCorrectly() {
        assertEquals("https://example.com/reality", CrawlerService.buildPageUrl("https://example.com/reality", "?page={page}", 1));
        assertEquals("https://example.com/reality?page=2", CrawlerService.buildPageUrl("https://example.com/reality", "?page={page}", 2));
        assertEquals("https://example.com/reality?typ=byty&page=3", CrawlerService.buildPageUrl("https://example.com/reality?typ=byty", "?page={page}", 3));
        assertEquals("https://example.com/reality/strana-4/", CrawlerService.buildPageUrl("https://example.com/reality", "/strana-{page}/", 4));
    }
}
