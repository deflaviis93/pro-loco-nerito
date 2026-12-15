package it.proloconerito.registro;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Nomi dei campi cambiati in una modifica, per i dettagli del registro: solo i nomi,
 * mai i valori (niente dati personali nel registro).
 *
 * <pre>
 * CampiCambiati.nuovo()
 *         .campo("telefono", prima.telefono(), form.getTelefono())
 *         .campo("residenza", ...)
 *         .dettagli();   // "campi: telefono" oppure null se non è cambiato nulla
 * </pre>
 */
public final class CampiCambiati {

    private final List<String> nomi = new ArrayList<>();

    private CampiCambiati() {
    }

    public static CampiCambiati nuovo() {
        return new CampiCambiati();
    }

    /** Testi vuoti e null contano uguali (il form trasforma i vuoti in null). */
    public CampiCambiati campo(String nome, Object prima, Object dopo) {
        if (!Objects.equals(normale(prima), normale(dopo)) && !nomi.contains(nome)) {
            nomi.add(nome);
        }
        return this;
    }

    public boolean vuoto() {
        return nomi.isEmpty();
    }

    /** "campi: telefono, residenza", o null se non è cambiato nulla. */
    public String dettagli() {
        return nomi.isEmpty() ? null : "campi: " + String.join(", ", nomi);
    }

    private static Object normale(Object valore) {
        return valore instanceof String s && s.isBlank() ? null : valore;
    }
}
