package it.proloconerito.sicurezza;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SicurezzaConfig {

    @Bean
    SecurityFilterChain filtriSicurezza(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(richieste -> richieste
                .requestMatchers("/login", "/error", "/favicon.ico", "/manifest.webmanifest",
                                 "/webjars/**", "/css/**", "/js/**", "/img/**", "/fonts/**",
                                 "/actuator/health", "/actuator/health/**").permitAll()
                // Si controllano i permessi, mai i ruoli (vedi CLAUDE.md). Nella cassa
                // ogni conto ha il suo permesso: lo controlla AccessoConti
                .requestMatchers("/eventi/nuovo", "/eventi/*/modifica").hasAuthority("EVENTI_GESTIONE")
                .requestMatchers(HttpMethod.POST, "/eventi/**").hasAuthority("EVENTI_GESTIONE")
                .requestMatchers("/eventi/**").hasAnyAuthority("CASSA_LETTURA", "EVENTI_GESTIONE")
                .anyRequest().authenticated())
            .formLogin(login -> login
                .loginPage("/login")
                .defaultSuccessUrl("/", false)
                .permitAll())
            .logout(logout -> logout
                .logoutSuccessUrl("/login?logout"));
        return http.build();
    }

    /** bcrypt, con prefisso {bcrypt} nell'hash: si potrà cambiare algoritmo senza migrazioni. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
