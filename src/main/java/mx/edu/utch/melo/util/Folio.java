package mx.edu.utch.melo.util;

/** Número corto y legible de una orden: los ids son UUID (ver VentaService), 36 caracteres que nadie lee en voz alta. */
public final class Folio {

    private static final int LARGO_CORTO = 4;

    private Folio() {
    }

    /** Los primeros caracteres del UUID en mayúsculas; un id que ya es corto se muestra tal cual. */
    public static String corto(String idOrden) {
        return idOrden.length() > LARGO_CORTO * 2
                ? idOrden.substring(0, LARGO_CORTO).toUpperCase()
                : idOrden;
    }
}
