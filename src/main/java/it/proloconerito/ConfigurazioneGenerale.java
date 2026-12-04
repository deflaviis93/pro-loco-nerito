package it.proloconerito;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class ConfigurazioneGenerale {

    /** Fuso orario dell'associazione: decide, per esempio, la data della serata. */
    public static final ZoneId FUSO = ZoneId.of("Europe/Rome");

    /** Orologio iniettabile: nei test si può fermare a un'ora precisa. */
    @Bean
    Clock orologio() {
        return Clock.system(FUSO);
    }
}
