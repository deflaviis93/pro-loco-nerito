package it.proloconerito.soci;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CodiceFiscaleTest {

    @Test
    void riconosceIlCarattereDiControllo() {
        // Esempio di scuola, persona inventata
        assertThat(CodiceFiscale.valido("RSSMRA85T10A562S")).isTrue();
        assertThat(CodiceFiscale.valido("RSSMRA85T10A562T")).isFalse();
    }

    @Test
    void ammetteLOmocodia() {
        String primi15 = "RSSMRA85T10A56N";
        assertThat(CodiceFiscale.valido(primi15 + CodiceFiscale.carattereDiControllo(primi15))).isTrue();
    }

    @Test
    void rifiutaLeFormeSbagliate() {
        assertThat(CodiceFiscale.valido(null)).isFalse();
        assertThat(CodiceFiscale.valido("RSSMRA85T10A562")).isFalse();
        assertThat(CodiceFiscale.valido("rssmra85t10a562s")).isFalse();
        assertThat(CodiceFiscale.valido("12345678901")).isFalse();
    }

    @Test
    void iCodiciDiProvaSonoValidi() {
        for (int i = 0; i < 50; i++) {
            assertThat(CodiceFiscale.valido(SociDiProva.codiceFiscale())).isTrue();
        }
    }
}
