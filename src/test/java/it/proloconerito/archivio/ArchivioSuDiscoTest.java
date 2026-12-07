package it.proloconerito.archivio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** L'archivio su disco del profilo dev e dei test. */
class ArchivioSuDiscoTest {

    @TempDir
    Path radice;

    @TempDir
    Path caricamenti;

    @Test
    void salvaRileggeEdElimina() throws Exception {
        var archivio = new ArchivioSuDisco(radice);
        Path file = Files.writeString(caricamenti.resolve("prova.pdf"), "%PDF-1.4 inventato");

        archivio.salva("documenti/abc-123", file, "application/pdf");
        assertThat(radice.resolve("documenti/abc-123")).exists();
        try (InputStream in = archivio.apri("documenti/abc-123")) {
            assertThat(new String(in.readAllBytes())).isEqualTo("%PDF-1.4 inventato");
        }

        archivio.elimina("documenti/abc-123");
        assertThatThrownBy(() -> archivio.apri("documenti/abc-123")).isInstanceOf(ArchivioNonDisponibile.class);
    }

    @Test
    void nientePercorsiFuoriDallaCartella() {
        var archivio = new ArchivioSuDisco(radice);
        assertThatThrownBy(() -> archivio.apri("../fuori")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> archivio.apri("/etc/passwd")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> archivio.apri("documenti//vuoto")).isInstanceOf(IllegalArgumentException.class);
    }
}
