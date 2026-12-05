ARG TOMCAT_BASE=tomcat:10.1.62-jre21-temurin-jammy
FROM ${TOMCAT_BASE}

USER root
RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl \
    && rm -rf /var/lib/apt/lists/* \
    && rm -rf /usr/local/tomcat/webapps/* \
    && mkdir -p /var/lib/realityweb \
    && chown -R 10001:10001 /usr/local/tomcat /var/lib/realityweb

COPY --chown=10001:10001 realityweb.war /usr/local/tomcat/webapps/realityweb.war

ENV HOME=/tmp
USER 10001:10001
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=5 \
    CMD curl --fail --silent http://127.0.0.1:8080/realityweb/api/public/bootstrap/status || exit 1

CMD ["catalina.sh", "run"]
