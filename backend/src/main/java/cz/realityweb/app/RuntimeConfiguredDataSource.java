package cz.realityweb.app;

import cz.realityweb.app.config.RuntimeConfiguration;
import cz.realityweb.app.config.RuntimeConfigurationVault;
import org.springframework.jdbc.datasource.AbstractDataSource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

final class RuntimeConfiguredDataSource extends AbstractDataSource {
    private final RuntimeConfigurationVault vault;

    RuntimeConfiguredDataSource(RuntimeConfigurationVault vault) {
        this.vault = vault;
    }

    @Override
    public Connection getConnection() throws SQLException {
        RuntimeConfiguration configuration = vault.read()
                .orElseThrow(() -> new SQLException("RealityWeb has not been configured."));
        return DriverManager.getConnection(configuration.jdbcUrl(), configuration.dbUsername(), configuration.dbPassword());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        RuntimeConfiguration configuration = vault.read()
                .orElseThrow(() -> new SQLException("RealityWeb has not been configured."));
        return DriverManager.getConnection(configuration.jdbcUrl(), username, password);
    }
}
