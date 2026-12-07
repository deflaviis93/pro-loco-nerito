package it.proloconerito.archivio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import software.amazon.awssdk.services.s3.S3Client;

/**
 * L'archivio S3 contro un server S3 compatibile in un container (S3Mock: le immagini di MinIO
 * non sono più pubbliche). Stesse impostazioni del client usato con Oracle Object Storage.
 */
@Testcontainers
class ArchivioS3Test {

    private static final String BUCKET = "proloco-test";

    @Container
    static final GenericContainer<?> S3 = new GenericContainer<>("adobe/s3mock:5.2.3")
            .withExposedPorts(9090)
            .waitingFor(Wait.forListeningPort());

    static ArchivioS3 archivio;

    @BeforeAll
    static void bucket() {
        var impostazioni = new ImpostazioniArchivio.S3("http://" + S3.getHost() + ":" + S3.getMappedPort(9090),
                "eu-milan-1", BUCKET, "chiave-di-prova", "segreto-di-prova");
        try (S3Client client = ArchivioS3.crea(impostazioni)) {
            client.createBucket(r -> r.bucket(BUCKET));
        }
        archivio = new ArchivioS3(impostazioni);
    }

    @AfterAll
    static void chiudi() {
        archivio.close();
    }

    @Test
    void salvaRileggeEdElimina(@TempDir Path cartella) throws Exception {
        Path file = cartella.resolve("prova.pdf");
        Files.writeString(file, "%PDF-1.4 documento inventato");

        archivio.salva("documenti/prova-1", file, "application/pdf");
        try (InputStream in = archivio.apri("documenti/prova-1")) {
            assertThat(new String(in.readAllBytes())).isEqualTo("%PDF-1.4 documento inventato");
        }

        archivio.elimina("documenti/prova-1");
        assertThatThrownBy(() -> archivio.apri("documenti/prova-1"))
                .isInstanceOf(ArchivioNonDisponibile.class)
                .hasMessageContaining("non è nell'archivio");
    }

    @Test
    void senzaConfigurazioneSpiegaCheManca(@TempDir Path cartella) throws Exception {
        Path file = Files.writeString(cartella.resolve("prova.pdf"), "%PDF-1.4");
        try (var nonConfigurato = new ArchivioS3(new ImpostazioniArchivio.S3(null, null, null, null, null))) {
            assertThatThrownBy(() -> nonConfigurato.salva("documenti/prova-2", file, "application/pdf"))
                    .isInstanceOf(ArchivioNonDisponibile.class)
                    .hasMessageContaining("non è configurato");
        }
    }

    @Test
    void leChiaviLeDecideLApp() {
        assertThatThrownBy(() -> archivio.apri("../segreti")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> archivio.apri("documenti/Nome Del File.pdf")).isInstanceOf(IllegalArgumentException.class);
    }
}
