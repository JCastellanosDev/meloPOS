package mx.edu.utch.melo.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FolioTest {

    @Test
    void acortaUnUuidASusPrimerosCaracteresEnMayusculas() {
        assertEquals("3F8A", Folio.corto("3f8a1c92-7d44-4e0b-9b1e-5a6c2d10e7aa"));
    }

    @Test
    void dejaIgualUnIdQueYaEsCorto() {
        assertEquals("1042", Folio.corto("1042"));
    }
}
