package mx.edu.utch.melo.vcard;

import java.util.List;

/**
 * Genera el texto de una o varias tarjetas vCard 3.0 (RFC 2426) concatenadas -- sin tocar el
 * sistema de archivos, eso es responsabilidad de VCardExportService. Usa CRLF ("\r\n") entre
 * líneas: es lo que exige el estándar y lo que da mejor compatibilidad con lectores de vCard.
 */
public final class VCardGenerator {

    private static final String EOL = "\r\n";

    private VCardGenerator() {
    }

    public static String generar(VCard vcard) {
        return generar(List.of(vcard));
    }

    public static String generar(List<VCard> vcards) {
        StringBuilder resultado = new StringBuilder();
        for (VCard vcard : vcards) {
            resultado.append(generarTarjeta(vcard));
        }
        return resultado.toString();
    }

    private static String generarTarjeta(VCard vcard) {
        StringBuilder tarjeta = new StringBuilder();
        tarjeta.append("BEGIN:VCARD").append(EOL);
        tarjeta.append("VERSION:3.0").append(EOL);
        tarjeta.append("FN:").append(escapar(vcard.nombre())).append(EOL);
        tarjeta.append("N:;").append(escapar(vcard.nombre())).append(";;;").append(EOL);
        tarjeta.append("TEL;TYPE=CELL:").append(vcard.telefono()).append(EOL);
        if (tieneValor(vcard.direccion())) {
            tarjeta.append("ADR;TYPE=HOME:;;").append(escapar(vcard.direccion())).append(";;;;").append(EOL);
        }
        if (tieneValor(vcard.notas())) {
            tarjeta.append("NOTE:").append(escapar(vcard.notas())).append(EOL);
        }
        tarjeta.append("END:VCARD").append(EOL);
        return tarjeta.toString();
    }

    private static boolean tieneValor(String texto) {
        return texto != null && !texto.isBlank();
    }

    /** Escapa \, coma, punto y coma y saltos de línea -- en ese orden, para no escapar dos veces
     * las barras invertidas que el propio escape de los demás caracteres introduce. */
    private static String escapar(String texto) {
        return texto
                .replace("\\", "\\\\")
                .replace(",", "\\,")
                .replace(";", "\\;")
                .replace("\r\n", "\\n")
                .replace("\n", "\\n");
    }
}
