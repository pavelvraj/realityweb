package cz.realityweb.app;

import cz.realityweb.app.config.RuntimeConfigurationVault;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.support.SpringBootServletInitializer;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;

import javax.sql.DataSource;

@SpringBootApplication
@EnableScheduling
public class RealityWebApplication extends SpringBootServletInitializer {
    public static void main(String[] args) {
        SpringApplication.run(RealityWebApplication.class, args);
    }

    @Override
    protected SpringApplicationBuilder configure(SpringApplicationBuilder application) {
        return application.sources(RealityWebApplication.class);
    }

    @Bean
    DataSource dataSource(RuntimeConfigurationVault vault) {
        return new RuntimeConfiguredDataSource(vault);
    }

    @Bean
    JdbcTemplate jdbcTemplate(DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }
}
