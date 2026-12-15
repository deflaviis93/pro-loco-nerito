package it.proloconerito.registro;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class CampiCambiatiTest {

    @Test
    void elencaSoloINomiDeiCampiCambiati() {
        var cambiati = CampiCambiati.nuovo()
                .campo("nome", "Aldo", "Aldo")
                .campo("telefono", "333 0000000", "333 1111111")
                .campo("data di nascita", LocalDate.of(1980, 1, 1), LocalDate.of(1980, 1, 2));
        assertThat(cambiati.dettagli()).isEqualTo("campi: telefono, data di nascita");
    }

    @Test
    void vuotoENullSonoUguali() {
        var cambiati = CampiCambiati.nuovo().campo("note", null, " ").campo("cap", "", null);
        assertThat(cambiati.vuoto()).isTrue();
        assertThat(cambiati.dettagli()).isNull();
    }
}
