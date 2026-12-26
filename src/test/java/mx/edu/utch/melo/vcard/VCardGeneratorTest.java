package mx.edu.utch.melo.vcard;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VCardGeneratorTest {

    @Test
    void generaUnaSolaTarjetaConLosCamposMinimos() {
        VCard vcard = new VCard("María López", "+526141234567", null, null);

        String resultado = VCardGenerator.generar(vcard);

        assertEquals(
                "BEGIN:VCARD\r\n"
                        + "VERSION:3.0\r\n"
                        + "FN:María López\r\n"
                        + "N:;María López;;;\r\n"
                        + "TEL;TYPE=CELL:+526141234567\r\n"
                        + "END:VCARD\r\n",
                resultado);
    }

    @Test
    void incluyeDireccionYNotasCuandoNoSonNulas() {
        VCard vcard = new VCard("Juan Pérez", "+526141234567", "Calle Hidalgo 100", "Cliente VIP");

        String resultado = VCardGenerator.generar(vcard);

        assertTrue(resultado.contains("ADR;TYPE=HOME:;;Calle Hidalgo 100;;;;\r\n"));
        assertTrue(resultado.contains("NOTE:Cliente VIP\r\n"));
    }

    @Test
    void noIncluyeAdrNiNoteCuandoEstanEnBlanco() {
        VCard vcard = new VCard("Juan Pérez", "+526141234567", "  ", "");

        String resultado = VCardGenerator.generar(vcard);

        assertTrue(resultado.contains("TEL;TYPE=CELL:+526141234567"));
        assertTrue(!resultado.contains("ADR"));
        assertTrue(!resultado.contains("NOTE"));
    }

    @Test
    void nombreConAcentosSeConservaSinEscapar() {
        VCard vcard = new VCard("José Muñóz", "+526141234567", null, null);

        String resultado = VCardGenerator.generar(vcard);

        assertTrue(resultado.contains("FN:José Muñóz\r\n"));
    }

    @Test
    void nombreConPuntoYComaNoRompeElFormato() {
        VCard vcard = new VCard("Juan; Pérez", "+526141234567", null, null);

        String resultado = VCardGenerator.generar(vcard);

        assertTrue(resultado.contains("FN:Juan\\; Pérez\r\n"));
        assertTrue(resultado.contains("N:;Juan\\; Pérez;;;\r\n"));
    }

    @Test
    void direccionConComasSeEscapaCorrectamente() {
        VCard vcard = new VCard("Ana Ruiz", "+526141234567", "Calle Uno 10, Colonia Centro", null);

        String resultado = VCardGenerator.generar(vcard);

        assertTrue(resultado.contains("ADR;TYPE=HOME:;;Calle Uno 10\\, Colonia Centro;;;;\r\n"));
    }

    @Test
    void barraInvertidaSeEscapaAntesQueLosDemasCaracteres() {
        VCard vcard = new VCard("Nombre\\Raro", "+526141234567", null, null);

        String resultado = VCardGenerator.generar(vcard);

        assertTrue(resultado.contains("FN:Nombre\\\\Raro\r\n"));
    }

    @Test
    void generaVariasTarjetasConcatenadasParaUnaListaDeClientes() {
        VCard uno = new VCard("José Pérez", "+526141234567", null, null);
        VCard dos = new VCard("María López", "+526149876543", null, null);

        String resultado = VCardGenerator.generar(List.of(uno, dos));

        int primerBegin = resultado.indexOf("BEGIN:VCARD");
        int primerEnd = resultado.indexOf("END:VCARD");
        int segundoBegin = resultado.indexOf("BEGIN:VCARD", primerBegin + 1);
        int segundoEnd = resultado.indexOf("END:VCARD", primerEnd + 1);

        assertTrue(primerBegin >= 0 && primerEnd > primerBegin);
        assertTrue(segundoBegin > primerEnd && segundoEnd > segundoBegin);
        assertTrue(resultado.contains("FN:José Pérez\r\n"));
        assertTrue(resultado.contains("FN:María López\r\n"));
    }
}
