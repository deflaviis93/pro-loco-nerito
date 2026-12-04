package it.proloconerito.sicurezza;

import java.io.Serial;
import java.util.Collection;
import java.util.Set;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** Utente in sessione. Le authority sono i PERMESSI dei suoi ruoli (es. CASSA_SCRITTURA). */
public final class UtenteAutenticato implements UserDetails, CredentialsContainer {

    @Serial
    private static final long serialVersionUID = 1L;

    private final long id;
    private final String username;
    private final String nome;
    private final String cognome;
    private final Set<GrantedAuthority> permessi;
    private String passwordHash;

    public UtenteAutenticato(long id, String username, String nome, String cognome,
                             String passwordHash, Set<GrantedAuthority> permessi) {
        this.id = id;
        this.username = username;
        this.nome = nome;
        this.cognome = cognome;
        this.passwordHash = passwordHash;
        this.permessi = Set.copyOf(permessi);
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
