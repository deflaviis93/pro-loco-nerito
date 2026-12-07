package it.proloconerito.documenti;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import it.proloconerito.archivio.ArchivioFile;
import it.proloconerito.archivio.FileRicevuto;
import it.proloconerito.documenti.DocumentiRepository.FileCaricato;

/**
 * Caricamento dei documenti: il file si controlla (FileRicevuto), si salva nell'archivio e poi
 * si salva la riga nel database. Se la riga non si salva, il file appena caricato si elimina.
 */
@Service
public class DocumentiService {

    private static final Logger log = LoggerFactory.getLogger(DocumentiService.class);

    /** Uguale a spring.servlet.multipart.max-file-size in application.yaml. */
    public static final long DIMENSIONE_MASSIMA = 20L * 1024 * 1024;

    private final DocumentiRepository documenti;
    private final ArchivioFile archivio;

    public DocumentiService(DocumentiRepository documenti, ArchivioFile archivio) {
        this.documenti = documenti;
        this.archivio = archivio;
    }

    /**
     * Carica un nuovo documento.
     *
     * @throws FileRicevuto.NonValido se il file manca, è troppo grande o non è PDF/JPEG/PNG
     * @throws it.proloconerito.archivio.ArchivioNonDisponibile se l'archivio non risponde
     */
    public long carica(DocumentoForm form, MultipartFile file, long caricatoDa) {
        try (FileRicevuto ricevuto = FileRicevuto.da(file, DIMENSIONE_MASSIMA)) {
            var caricato = new FileCaricato("documenti/" + UUID.randomUUID(), ricevuto.nome(), ricevuto.mime(),
                    ricevuto.dimensione(), ricevuto.sha256());
            archivio.salva(caricato.chiave(), ricevuto.percorso(), caricato.tipoMime());
            try {
                return documenti.inserisci(form, caricato, caricatoDa);
            } catch (RuntimeException e) {
                try {
                    archivio.elimina(caricato.chiave());
                } catch (RuntimeException eliminazione) {
                    log.warn("File {} rimasto nell'archivio senza documento: {}", caricato.chiave(),
                            eliminazione.getMessage());
                }
                throw e;
            }
        }
    }
}
