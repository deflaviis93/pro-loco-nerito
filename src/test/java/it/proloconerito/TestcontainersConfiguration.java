package it.proloconerito;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

import it.proloconerito.email.EmailDiProva;

/**
 * Postgres vero per i test, inizializzato con lo stesso script del compose:
 * l'app si collega come proloco_app e Flyway come proloco_owner, come in produzione.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    static final String OWNER_PASSWORD = "owner-test";
    static final String APP_PASSWORD = "app-test";

    @Bean
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:16")
                .withEnv("DB_OWNER_PASSWORD", OWNER_PASSWORD)
                .withEnv("DB_APP_PASSWORD", APP_PASSWORD)
                .withCopyFileToContainer(
                        MountableFile.forHostPath("docker/01-crea-utenti.sh"),
                        "/docker-entrypoint-initdb.d/01-crea-utenti.sh");
    }

    /** Le email dei test non partono: si leggono da qui. */
    @Bean
    @Primary
    EmailDiProva emailDiProva() {
        return new EmailDiProva();
    }

    @Bean
    DynamicPropertyRegistrar proprietaDatabase(PostgreSQLContainer postgres) {
        return registry -> {
            registry.add("spring.datasource.url", postgres::getJdbcUrl);
            registry.add("spring.datasource.username", () -> "proloco_app");
            registry.add("spring.datasource.password", () -> APP_PASSWORD);
            registry.add("spring.flyway.user", () -> "proloco_owner");
            registry.add("spring.flyway.password", () -> OWNER_PASSWORD);
        };
    }
}
