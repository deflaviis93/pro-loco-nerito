package it.proloconerito.archivio;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** File in una cartella del disco: per lo sviluppo e i test (proloco.archivio.tipo=disco). */
public class ArchivioSuDisco implements ArchivioFile {

    private final Path radice;

    public ArchivioSuDisco(Path radice) {
        this.radice = radice.toAbsolutePath().normalize();
    }

    @Override
    public void salva(String chiave, Path file, String tipoMime) {
        Path destinazione = percorso(chiave);
        try {
            Files.createDirectories(destinazione.getParent());
            Path temporaneo = Files.createTempFile(destinazione.getParent(), ".caricamento-", ".tmp");
            Files.copy(file, temporaneo, StandardCopyOption.REPLACE_EXISTING);
            Files.move(temporaneo, destinazione, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new ArchivioNonDisponibile("Non è stato possibile salvare il file. Riprova più tardi.", e);
        }
    }

    @Override
    public InputStream apri(String chiave) {
        try {
            return Files.newInputStream(percorso(chiave));
        } catch (NoSuchFileException e) {
            throw new ArchivioNonDisponibile("Il file non è nell'archivio.", e);
        } catch (IOException e) {
            throw new ArchivioNonDisponibile("Non è stato possibile leggere il file. Riprova più tardi.", e);
        }
    }

    @Override
    public void elimina(String chiave) {
        try {
            Files.deleteIfExists(percorso(chiave));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Path percorso(String chiave) {
        Path percorso = radice.resolve(ArchivioFile.controlla(chiave)).normalize();
        if (!percorso.startsWith(radice)) {
            throw new IllegalArgumentException("Chiave dell'archivio non valida");
        }
        return percorso;
    }
}
