package it.proloconerito.archivio;

import java.io.InputStream;
import java.net.URI;
import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/**
 * File in un bucket S3 compatibile: Oracle Object Storage in staging e produzione, MinIO nei test.
 * Il bucket è privato: i file passano sempre dall'app, che controlla i permessi.
 * Se le variabili ARCHIVIO_S3_* mancano l'app parte lo stesso, e caricamento e download
 * rispondono con un messaggio chiaro (come per le email).
 */
public class ArchivioS3 implements ArchivioFile, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(ArchivioS3.class);

    private final ImpostazioniArchivio.S3 impostazioni;
    private final S3Client client;

    public ArchivioS3(ImpostazioniArchivio.S3 impostazioni) {
        this.impostazioni = impostazioni;
        this.client = impostazioni != null && impostazioni.configurato() ? crea(impostazioni) : null;
        if (client == null) {
            log.warn("Archivio S3 non configurato (variabili ARCHIVIO_S3_*): caricamento e download dei file non funzionano");
        }
    }

    static S3Client crea(ImpostazioniArchivio.S3 s3) {
        return S3Client.builder()
                .endpointOverride(URI.create(s3.endpoint()))
                .region(Region.of(s3.regione()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(s3.accessKey(), s3.secretKey())))
                // Oracle vuole il bucket nel percorso, non nel nome host
                .forcePathStyle(true)
                // Dalla 2.30 l'SDK aggiunge checksum CRC che non tutti gli S3 compatibili accettano
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .httpClient(UrlConnectionHttpClient.create())
                .build();
    }

    @Override
    public void salva(String chiave, Path file, String tipoMime) {
        ArchivioFile.controlla(chiave);
        try {
            cliente().putObject(r -> r.bucket(impostazioni.bucket()).key(chiave).contentType(tipoMime),
                    RequestBody.fromFile(file));
        } catch (SdkException e) {
            log.warn("File non salvato nell'archivio S3: {}", e.getMessage());
            throw new ArchivioNonDisponibile("Non è stato possibile salvare il file. Riprova più tardi.", e);
        }
    }

    @Override
    public InputStream apri(String chiave) {
        ArchivioFile.controlla(chiave);
        try {
            return cliente().getObject(r -> r.bucket(impostazioni.bucket()).key(chiave));
        } catch (NoSuchKeyException e) {
            log.warn("File mancante nell'archivio S3: {}", chiave);
            throw new ArchivioNonDisponibile("Il file non è nell'archivio.", e);
        } catch (SdkException e) {
            log.warn("File non letto dall'archivio S3: {}", e.getMessage());
            throw new ArchivioNonDisponibile("Non è stato possibile leggere il file. Riprova più tardi.", e);
        }
    }

    @Override
    public void elimina(String chiave) {
        ArchivioFile.controlla(chiave);
        cliente().deleteObject(r -> r.bucket(impostazioni.bucket()).key(chiave));
    }

    private S3Client cliente() {
        if (client == null) {
            throw new ArchivioNonDisponibile("L'archivio dei file non è configurato: avvisa l'amministratore.", null);
        }
        return client;
    }

    @Override
    public void close() {
        if (client != null) {
            client.close();
        }
    }
}
