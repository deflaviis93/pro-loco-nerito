package it.proloconerito.sicurezza;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Dati del primo amministratore, dalle variabili PROLOCO_ADMIN_* (mai nel repository). */
@ConfigurationProperties("proloco.admin")
public record AmministratoreProperties(
        String username,
        String email,
        String nome,
        String cognome,
        String password,
        @DefaultValue({"ADMIN", "TESORIERE"}) List<String> ruoli) {

    boolean completo() {
        return pieno(username) && pieno(email) && pieno(nome) && pieno(cognome) && pieno(password);
    }

    private static boolean pieno(String s) {
        return s != null && !s.isBlank();
    }
}
