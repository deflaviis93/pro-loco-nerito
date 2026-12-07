package it.proloconerito.sicurezza;

import java.io.Serial;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** Utente in sessione. Le authority sono i PERMESSI dei suoi ruoli (es. CASSA_LETTURA). */
public final class UtenteAutenticato implements UserDetails, CredentialsContainer {

    @Serial
    private static final long serialVersionUID = 1L;

    private final long id;
    private final String username;
    private final String nome;
    private final String cognome;
    private final Set<GrantedAuthority> permessi;
    private final List<String> ruoli;
    private String passwordHash;

    public UtenteAutenticato(long id, String username, String nome, String cognome,
                             String passwordHash, Set<GrantedAuthority> permessi) {
        this(id, username, nome, cognome, passwordHash, permessi, List.of());
    }

    /** @param ruoli codici dei ruoli, solo da mostrare: i controlli si fanno sui permessi */
    public UtenteAutenticato(long id, String username, String nome, String cognome,
                             String passwordHash, Set<GrantedAuthority> permessi, List<String> ruoli) {
        this.id = id;
        this.username = username;
        this.nome = nome;
        this.cognome = cognome;
        this.passwordHash = passwordHash;
        this.permessi = Set.copyOf(permessi);
        this.ruoli = List.copyOf(ruoli);
    }

    public long getId() {
        return id;
    }

    public String getNome() {
        return nome;
    }

    public String getCognome() {
        return cognome;
    }

    public String getNomeCompleto() {
        return nome + " " + cognome;
    }

    /**
     * I ruoli da mostrare, es. "Amministratore · Tesoriere". SOCIO si mostra solo se
     * è l'unico ruolo; nessun ruolo = stringa vuota.
     */
    public String getRuoliLeggibili() {
        List<String> daMostrare = ruoli.size() > 1 ? ruoli.stream().filter(r -> !r.equals("SOCIO")).toList() : ruoli;
        return String.join(" · ", daMostrare.stream().map(UtenteAutenticato::leggibile).toList());
    }

    /** ADMIN → "Amministratore", CASSA_SERALE → "Cassa serale". */
    static String leggibile(String ruolo) {
        if (ruolo.equals("ADMIN")) {
            return "Amministratore";
        }
        String testo = ruolo.replace('_', ' ').toLowerCase(Locale.ITALY);
        return Character.toUpperCase(testo.charAt(0)) + testo.substring(1);
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return permessi;
    }

    @Override
    public void eraseCredentials() {
        passwordHash = null;
    }
}
