package it.proloconerito.archivio;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Impostazioni dell'archivio dei file (variabili ARCHIVIO_*).
 *
 * @param tipo     "s3" (staging e produzione) oppure "disco" (sviluppo e test)
 * @param cartella cartella dei file per il tipo "disco"
 * @param s3       bucket S3 compatibile (Oracle Object Storage) per il tipo "s3"
 */
@ConfigurationProperties("proloco.archivio")
public record ImpostazioniArchivio(@DefaultValue("s3") String tipo,
                                   @DefaultValue("dati/archivio") String cartella,
                                   @DefaultValue S3 s3) {

    /**
     * @param endpoint  es. https://&lt;namespace&gt;.compat.objectstorage.&lt;regione&gt;.oraclecloud.com
     * @param regione   es. eu-milan-1
     * @param bucket    es. proloco-prod
     * @param accessKey Customer Secret Key di Oracle (access key)
     * @param secretKey Customer Secret Key di Oracle (secret)
     */
    public record S3(String endpoint, String regione, String bucket, String accessKey, String secretKey) {

        public boolean configurato() {
            return pieno(endpoint) && pieno(regione) && pieno(bucket) && pieno(accessKey) && pieno(secretKey);
        }

        private static boolean pieno(String valore) {
            return valore != null && !valore.isBlank();
        }
    }
}
