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
}
