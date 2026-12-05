package cz.realityweb.app.config;

public record RuntimeConfiguration(
        String dbHost, int dbPort, String dbName, String dbUsername, String dbPassword,
        String smtpHost, int smtpPort, String smtpUsername, String smtpPassword,
        String smtpFrom, String adminContactEmail) {
    public String jdbcUrl() {
        return "jdbc:postgresql://" + dbHost + ":" + dbPort + "/" + dbName
                + "?connectTimeout=10&socketTimeout=20&sslmode=prefer";
    }

    @Override
    public String toString() {
        return "RuntimeConfiguration[dbHost=" + dbHost + ", dbName=" + dbName
                + ", dbUsername=" + dbUsername + ", dbPassword=<redacted>, smtpHost="
                + smtpHost + ", smtpUsername=" + smtpUsername + ", smtpPassword=<redacted>]";
    }
}
