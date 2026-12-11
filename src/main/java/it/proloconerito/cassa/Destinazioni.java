package it.proloconerito.cassa;

import java.util.ArrayList;
import java.util.List;

/**
 * Le scelte di "a cosa sono destinati i soldi" nel form di un movimento: un gruppo per
 * evento attivo, con l'evento intero e le sue voci attive.
 */
public record Destinazioni(List<Gruppo> gruppi) {

    /** Una scelta: valore del campo del form ("3" o "3-7") ed etichetta. */
    public record Scelta(String valore, String etichetta) {
    }

    public record Gruppo(String evento, List<Scelta> scelte) {
    }

    public static Destinazioni di(List<Evento> eventi, List<VoceEvento> voci) {
        return new Destinazioni(eventi.stream().map(e -> {
            var scelte = new ArrayList<Scelta>();
            scelte.add(new Scelta(String.valueOf(e.id()), e.nome() + " (senza voce)"));
            voci.stream().filter(v -> v.eventoId() == e.id())
                    .forEach(v -> scelte.add(new Scelta(e.id() + "-" + v.id(), v.nome())));
            return new Gruppo(e.nome(), List.copyOf(scelte));
        }).toList());
    }

    public boolean vuote() {
        return gruppi.isEmpty();
    }
}
