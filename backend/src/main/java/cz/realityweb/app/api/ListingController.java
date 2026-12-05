package cz.realityweb.app.api;

import cz.realityweb.app.jobs.CrawlerService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api")
public class ListingController {
    private final JdbcTemplate jdbc;

    public ListingController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/listings")
    public List<ListingDto> search(
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String propertyType,
            @RequestParam(required = false) String offerType,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) String q) {
        StringBuilder sql = new StringBuilder("""
                SELECT l.id, s.name AS source_name, l.title, l.city, l.address, l.property_type,
                       l.offer_type, l.price, l.currency, l.area_m2, l.rooms, l.description,
                       l.url, l.image_url, l.fetched_at
                FROM rw_listings l JOIN rw_sources s ON s.id = l.source_id
                WHERE s.state = 'ACTIVE'
                """);
        List<Object> parameters = new ArrayList<>();
        if (city != null && !city.isBlank()) {
            sql.append(" AND lower(l.city) LIKE lower(?)");
            parameters.add("%" + city.trim() + "%");
        }
        if (propertyType != null && List.of("BYT", "DUM", "POZEMEK").contains(propertyType)) {
            sql.append(" AND l.property_type = ?");
            parameters.add(propertyType);
        }
        if (offerType != null && List.of("PRODEJ", "PRONAJEM").contains(offerType)) {
            sql.append(" AND l.offer_type = ?");
            parameters.add(offerType);
        }
        if (maxPrice != null && maxPrice.signum() > 0) {
            sql.append(" AND l.price <= ?");
            parameters.add(maxPrice);
        }
        if (q != null && !q.isBlank()) {
            sql.append(" AND (l.title ILIKE ? OR l.city ILIKE ? OR coalesce(l.address,'') ILIKE ? OR s.name ILIKE ?)");
            String pattern = "%" + q.trim() + "%";
            parameters.add(pattern);
            parameters.add(pattern);
            parameters.add(pattern);
            parameters.add(pattern);
        }
        sql.append(" ORDER BY l.fetched_at DESC LIMIT 100");
        return jdbc.query(sql.toString(), (rs, row) -> new ListingDto(
                rs.getLong("id"), rs.getString("source_name"), rs.getString("title"),
                rs.getString("city"), rs.getString("address"), rs.getString("property_type"),
                rs.getString("offer_type"), rs.getBigDecimal("price"), rs.getString("currency"),
                rs.getBigDecimal("area_m2"), rs.getString("rooms"), rs.getString("description"),
                rs.getString("url"), rs.getString("image_url"), iso(rs.getTimestamp("fetched_at"))),
                parameters.toArray());
    }

    @GetMapping("/listings/{id}")
    public ListingDto detail(@PathVariable long id) {
        try {
            return jdbc.queryForObject("""
                    SELECT l.id, s.name AS source_name, l.title, l.city, l.address, l.property_type,
                           l.offer_type, l.price, l.currency, l.area_m2, l.rooms, l.description,
                           l.url, l.image_url, l.fetched_at
                    FROM rw_listings l JOIN rw_sources s ON s.id = l.source_id
                    WHERE l.id = ? AND s.state = 'ACTIVE'
                    """, (rs, row) -> new ListingDto(
                    rs.getLong("id"), rs.getString("source_name"), rs.getString("title"),
                    rs.getString("city"), rs.getString("address"), rs.getString("property_type"),
                    rs.getString("offer_type"), rs.getBigDecimal("price"), rs.getString("currency"),
                    rs.getBigDecimal("area_m2"), rs.getString("rooms"), rs.getString("description"),
                    rs.getString("url"), rs.getString("image_url"), iso(rs.getTimestamp("fetched_at"))), id);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Nabídka nebyla nalezena.");
        }
    }

    private String iso(Timestamp timestamp) {
        return timestamp == null ? "" : timestamp.toInstant().toString();
    }

    public record ListingDto(long id, String sourceName, String title, String city, String address,
                             String propertyType, String offerType, BigDecimal price, String currency,
                             BigDecimal areaM2, String rooms, String description, String url,
                             String imageUrl, String fetchedAt) {}
}
