package it.proloconerito.cassa;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import it.proloconerito.archivio.ArchivioFile;
import it.proloconerito.archivio.FileRicevuto;
import it.proloconerito.cassa.GiustificativiRepository.FileCaricato;

/**
 * Pagine dei giustificativi: le foto arrivano già compresse dal browser (app.js), qui si
 * controllano tutte (tipo dai primi byte, dimensione, numero) e solo dopo si salvano
 * nell'archivio. La riga nel database la scrive chi chiama; se fallisce, si chiama
 * {@link #eliminaDallArchivio} per non lasciare file orfani.
 */
@Service
public class GiustificativiService {

    private static final Logger log = LoggerFactory.getLogger(GiustificativiService.class);

    /** Per pagina: le foto compresse sono sotto il mega, il limite serve per i PDF. */
    public static final long DIMENSIONE_MASSIMA = 20L * 1024 * 1024;

    /** Pagine per giustificativo. */
    public static final int PAGINE_MASSIME = 10;

    private final ArchivioFile archivio;
    private final GiustificativiRepository giustificativi;

    public GiustificativiService(ArchivioFile archivio, GiustificativiRepository giustificativi) {
        this.archivio = archivio;
        this.giustificativi = giustificativi;
    }

    /** I file davvero scelti: il browser manda una parte vuota quando non si sceglie niente. */
    public static List<MultipartFile> scelti(List<MultipartFile> file) {
        return file == null ? List.of() : file.stream().filter(f -> f != null && !f.isEmpty()).toList();
    }

    /**
     * Controlla tutte le pagine e poi le salva nell'archivio (nessuna se una non va bene).
     *
     * @throws FileRicevuto.NonValido se una pagina non è PDF/JPEG/PNG, è troppo grande o sono troppe
     * @throws it.proloconerito.archivio.ArchivioNonDisponibile se l'archivio non risponde
     */
    public List<FileCaricato> salvaNellArchivio(List<MultipartFile> file) {
        List<MultipartFile> scelti = scelti(file);
        if (scelti.size() > PAGINE_MASSIME) {
            throw new FileRicevuto.NonValido("Al massimo " + PAGINE_MASSIME + " pagine per giustificativo");
        }
        List<FileRicevuto> ricevuti = new ArrayList<>();
        List<FileCaricato> caricati = new ArrayList<>();
        try {
            for (MultipartFile f : scelti) {
                ricevuti.add(FileRicevuto.da(f, DIMENSIONE_MASSIMA));
            }
            for (FileRicevuto r : ricevuti) {
                var caricato = new FileCaricato("giustificativi/" + UUID.randomUUID(), r.nome(), r.mime(),
                        r.dimensione(), r.sha256());
                archivio.salva(caricato.chiave(), r.percorso(), caricato.tipoMime());
                caricati.add(caricato);
            }
            return caricati;
        } catch (RuntimeException e) {
            eliminaDallArchivio(caricati);
            throw e;
        } finally {
            ricevuti.forEach(FileRicevuto::close);
        }
    }

    /** Toglie dall'archivio pagine salvate per un giustificativo che poi non è stato registrato. */
    public void eliminaDallArchivio(List<FileCaricato> caricati) {
        for (FileCaricato f : caricati) {
            try {
                archivio.elimina(f.chiave());
            } catch (RuntimeException e) {
                log.warn("File {} rimasto nell'archivio senza giustificativo: {}", f.chiave(), e.getMessage());
            }
        }
    }

    /** Aggiunge un giustificativo a un movimento già registrato; restituisce il numero progressivo. */
    public long aggiungi(long movimentoId, List<MultipartFile> file, long utenteId) {
        if (scelti(file).isEmpty()) {
            throw new FileRicevuto.NonValido("Scegli la foto o il PDF del giustificativo");
        }
        List<FileCaricato> caricati = salvaNellArchivio(file);
        try {
            long numero = giustificativi.inserisci(movimentoId, utenteId, caricati);
            log.info("Giustificativo n. {} aggiunto al movimento {} dall'utente {}", numero, movimentoId, utenteId);
            return numero;
        } catch (RuntimeException e) {
            eliminaDallArchivio(caricati);
            throw e;
        }
    }
}
