package cz.realityweb.app;

import cz.realityweb.app.jobs.CrawlerService;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertThrows;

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
}
