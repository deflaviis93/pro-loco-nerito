package it.proloconerito.archivio;

import java.nio.file.Path;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Sceglie l'archivio con proloco.archivio.tipo: "s3" (predefinito) oppure "disco". */
@Configuration(proxyBeanMethods = false)
public class ConfigurazioneArchivio {

    @Bean
    @ConditionalOnProperty(name = "proloco.archivio.tipo", havingValue = "s3", matchIfMissing = true)
    ArchivioS3 archivioS3(ImpostazioniArchivio impostazioni) {
        return new ArchivioS3(impostazioni.s3());
    }

    @Bean
    @ConditionalOnProperty(name = "proloco.archivio.tipo", havingValue = "disco")
    ArchivioSuDisco archivioSuDisco(ImpostazioniArchivio impostazioni) {
        return new ArchivioSuDisco(Path.of(impostazioni.cartella()));
    }
}
