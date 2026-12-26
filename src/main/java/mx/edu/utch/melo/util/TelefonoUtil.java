package mx.edu.utch.melo.util;

/**
 * Normalización de teléfonos capturados en la app (ver ClienteValidator, que ya exige solo dígitos
 * y un "+" opcional al capturar -- esta utilidad es la limpieza defensiva para datos que pudieran
 * venir con otro formato, y la que decide cómo exportar un teléfono a un estándar externo como vCard).
 */
public final class TelefonoUtil {

    /** Longitud de un número celular mexicano sin lada país (ver CLAUDE.md: MXN/México). */
    private static final int LONGITUD_NACIONAL_MX = 10;
    private static final String LADA_PAIS_MX = "52";

    private TelefonoUtil() {
    }

    /** Deja solo los dígitos del teléfono; null/vacío da cadena vacía. */
    public static String soloDigitos(String telefono) {
        if (telefono == null) {
            return "";
        }
        return telefono.replaceAll("\\D", "");
    }

    /** Un teléfono se considera válido para exportar si, ya limpio de todo lo que no sea dígito, tiene
     * entre 7 y 15 dígitos -- mismo rango que ya exige ClienteValidator al capturarlo. */
    public static boolean esValido(String telefono) {
        int longitud = soloDigitos(telefono).length();
        return longitud >= 7 && longitud <= 15;
    }

    /**
     * Formato E.164-ish para exportar a vCard, o {@code null} si el teléfono no es válido (ver
     * {@link #esValido(String)}). Un "+" ya presente en el dato original se respeta tal cual (el
     * cliente ya lo capturó con lada país incluida, ver ClienteValidator). Un número nacional de 10
     * dígitos sin "+" se asume mexicano y se le antepone "+52" (el negocio opera en México, ver
     * CLAUDE.md). Un número de 12 dígitos que ya empieza con "52" se interpreta como lada país +
     * nacional y se le antepone "+". Cualquier otro largo se deja tal cual, sin inventar una lada
     * que no se puede confirmar.
     */
    public static String paraVCard(String telefono) {
        if (!esValido(telefono)) {
            return null;
        }
        String digitos = soloDigitos(telefono);
        if (telefono.trim().startsWith("+")) {
            return "+" + digitos;
        }
        if (digitos.length() == LONGITUD_NACIONAL_MX) {
            return "+" + LADA_PAIS_MX + digitos;
        }
        if (digitos.length() == LONGITUD_NACIONAL_MX + LADA_PAIS_MX.length() && digitos.startsWith(LADA_PAIS_MX)) {
            return "+" + digitos;
        }
        return digitos;
    }
}
