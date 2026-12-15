package it.proloconerito.sicurezza;

import java.time.Duration;
import java.util.UUID;

import javax.sql.DataSource;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.rememberme.JdbcTokenRepositoryImpl;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

import it.proloconerito.web.UtenteNeiLog;

@Configuration
public class SicurezzaConfig {

    /** "Ricordami": dopo quanto tempo senza usare l'app bisogna rientrare con la password. */
    public static final Duration DURATA_RICORDAMI = Duration.ofDays(30);

    private static final String[] RISORSE_STATICHE = {"/favicon.ico", "/manifest.webmanifest",
            "/webjars/**", "/css/**", "/js/**", "/img/**", "/fonts/**"};

    /**
     * File statici: pubblici e senza "ricordami". Altrimenti, a sessione scaduta, CSS e
     * immagini chiesti in parallelo userebbero tutti insieme lo stesso cookie, che cambia a
     * ogni uso: il secondo sembrerebbe un cookie rubato e l'utente verrebbe buttato fuori.
     */
    @Bean
    @Order(1)
    SecurityFilterChain filtriRisorseStatiche(HttpSecurity http) throws Exception {
        http
            .securityMatcher(RISORSE_STATICHE)
            .authorizeHttpRequests(richieste -> richieste.anyRequest().permitAll())
            .requestCache(cache -> cache.disable())
            .securityContext(contesto -> contesto.disable())
            .sessionManagement(sessione -> sessione.disable())
            // Spring Security vieterebbe la cache (no-store) anche ai file statici: a ogni pagina
            // il telefono riscaricherebbe CSS e font e l'aspetto cambierebbe dopo un attimo.
            // La durata la decide spring.web.resources.cache (URL con l'impronta del contenuto).
            .headers(intestazioni -> intestazioni.cacheControl(cache -> cache.disable()));
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain filtriSicurezza(HttpSecurity http, UtentiDetailsService utenti,
                                        PersistentTokenRepository dispositivi) throws Exception {
        http
            .authorizeHttpRequests(richieste -> richieste
                .requestMatchers("/login", "/error", "/actuator/health", "/actuator/health/**").permitAll()
                // Link di invito e di reset, password dimenticata
                .requestMatchers("/accesso/**").permitAll()
                // Si controllano i permessi, mai i ruoli (vedi CLAUDE.md). Nella cassa
                // ogni conto ha il suo permesso: lo controlla AccessoConti
                .requestMatchers("/eventi/nuovo", "/eventi/*/modifica").hasAuthority("EVENTI_GESTIONE")
                .requestMatchers(HttpMethod.POST, "/eventi/**").hasAuthority("EVENTI_GESTIONE")
                .requestMatchers("/eventi/**").hasAnyAuthority("CASSA_LETTURA", "EVENTI_GESTIONE")
                // Soci: anagrafica con SOCI_*; chi può toccare email e accesso lo decide AccessoSoci
                .requestMatchers("/soci/nuovo", "/soci/*/modifica").hasAnyAuthority("SOCI_SCRITTURA", "UTENTI_GESTIONE")
                .requestMatchers(HttpMethod.POST, "/soci/**").hasAnyAuthority("SOCI_SCRITTURA", "UTENTI_GESTIONE")
                .requestMatchers("/soci/**").hasAnyAuthority("SOCI_LETTURA", "UTENTI_GESTIONE")
                .requestMatchers("/utenti/**").hasAuthority("UTENTI_GESTIONE")
                // Documenti: i riservati al direttivo li controlla AccessoDocumenti
                .requestMatchers("/documenti/nuovo", "/documenti/*/modifica").hasAuthority("DOCUMENTI_CARICA")
                .requestMatchers(HttpMethod.POST, "/documenti/**").hasAuthority("DOCUMENTI_CARICA")
                .requestMatchers("/documenti/**").hasAnyAuthority("DOCUMENTI_LETTURA", "DOCUMENTI_CARICA")
                .anyRequest().authenticated())
            // I link di invito e reset contengono il token: non va passato ad altri siti
            .headers(intestazioni -> intestazioni
                .referrerPolicy(r -> r.policy(ReferrerPolicy.SAME_ORIGIN)))
            .formLogin(login -> login
                .loginPage("/login")
                .defaultSuccessUrl("/", false)
                .permitAll())
            // Token nel database (tabella persistent_logins), cambiato a ogni uso; l'uscita lo cancella
            .rememberMe(ricordami -> ricordami
                .tokenRepository(dispositivi)
                .userDetailsService(utenti)
                .tokenValiditySeconds((int) DURATA_RICORDAMI.toSeconds())
                .rememberMeParameter("ricordami")
                .rememberMeCookieName("ricordami")
                // Con i token nel database la chiave serve solo a riconoscere l'autenticazione
                .key(UUID.randomUUID().toString()))
            .logout(logout -> logout
                .logoutSuccessUrl("/login?logout"))
            // Log: l'id dell'utente in ogni riga, gli accessi negati (gli accessi in EventiAccesso)
            .addFilterAfter(new UtenteNeiLog(), AnonymousAuthenticationFilter.class)
            .exceptionHandling(eccezioni -> eccezioni.accessDeniedHandler(new AccessoNegatoNeiLog()));
        return http.build();
    }

    @Bean
    PersistentTokenRepository dispositiviRicordati(DataSource dataSource) {
        var repository = new JdbcTokenRepositoryImpl();
        repository.setDataSource(dataSource);
        return repository;
    }

    /** bcrypt, con prefisso {bcrypt} nell'hash: si potrà cambiare algoritmo senza migrazioni. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
