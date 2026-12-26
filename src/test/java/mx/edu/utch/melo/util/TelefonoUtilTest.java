package mx.edu.utch.melo.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelefonoUtilTest {

    @Test
    void soloDigitosConNullDaCadenaVacia() {
        assertEquals("", TelefonoUtil.soloDigitos(null));
    }

    @Test
    void soloDigitosConVacioDaCadenaVacia() {
        assertEquals("", TelefonoUtil.soloDigitos(""));
    }

    @Test
    void soloDigitosQuitaGuiones() {
        assertEquals("6141234567", TelefonoUtil.soloDigitos("614-123-4567"));
    }

    @Test
    void soloDigitosQuitaParentesisYEspacios() {
        assertEquals("6141234567", TelefonoUtil.soloDigitos("(614) 123 4567"));
    }

    @Test
    void soloDigitosDejaIgualUnNumeroYaLimpio() {
        assertEquals("6141234567", TelefonoUtil.soloDigitos("6141234567"));
    }

    @Test
    void esValidoConNullEsFalso() {
        assertFalse(TelefonoUtil.esValido(null));
    }

    @Test
    void esValidoConVacioEsFalso() {
        assertFalse(TelefonoUtil.esValido(""));
    }

    @Test
    void esValidoConSoloEspaciosEsFalso() {
        assertFalse(TelefonoUtil.esValido("   "));
    }

    @Test
    void esValidoConMenosDeSieteDigitosEsFalso() {
        assertFalse(TelefonoUtil.esValido("12345"));
    }

    @Test
    void esValidoConDiezDigitosEsVerdadero() {
        assertTrue(TelefonoUtil.esValido("6141234567"));
    }

    @Test
    void esValidoConMasDeQuinceDigitosEsFalso() {
        assertFalse(TelefonoUtil.esValido("1234567890123456"));
    }

    @Test
    void paraVCardConNumeroInvalidoDaNull() {
        assertNull(TelefonoUtil.paraVCard("123"));
    }

    @Test
    void paraVCardConNumeroNacionalDeDiezDigitosAntepone52() {
        assertEquals("+526141234567", TelefonoUtil.paraVCard("6141234567"));
    }

    @Test
    void paraVCardConGuionesYParentesisNormalizaYAntepone52() {
        assertEquals("+526141234567", TelefonoUtil.paraVCard("614-123-4567"));
        assertEquals("+526141234567", TelefonoUtil.paraVCard("(614) 123 4567"));
    }

    @Test
    void paraVCardConDoceDigitosQueYaEmpiezanCon52NoDuplicaLaLada() {
        assertEquals("+526141234567", TelefonoUtil.paraVCard("526141234567"));
    }

    @Test
    void paraVCardConMasSignoRespetaElPrefijoYaCapturado() {
        assertEquals("+526141234567", TelefonoUtil.paraVCard("+526141234567"));
    }

    @Test
    void paraVCardConMasSignoYFormatoConEspaciosRespetaElPrefijo() {
        assertEquals("+16135551234", TelefonoUtil.paraVCard("+1 613 555 1234"));
    }

    @Test
    void paraVCardConLargoAmbiguoNoInventaLada() {
        // 8 dígitos: ni nacional MX (10) ni lada+nacional (12) -- no se asume nada.
        assertEquals("12345678", TelefonoUtil.paraVCard("12345678"));
    }
}
