package mx.edu.utch.melo.view;

import javafx.scene.text.Font;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

/**
 * Carga las fuentes de la marca (Barlow, licencia OFL, ver fonts/OFL.txt) una sola vez al arrancar.
 * Se hace aquí y no con {@code @font-face} en styles.css porque JavaFX no logra cargar la URL de
 * {@code @font-face} cuando la ruta del proyecto tiene espacios ("Mis proyectos /..."): solo
 * registra un INFO en el log y la app se queda con la fuente del sistema, sin ningún error visible.
 */
public final class Tipografia {

    private static final String RUTA = "/mx/edu/utch/melo/fonts/";
    private static final String[] ARCHIVOS = {
            "Barlow-Regular.ttf", "Barlow-Medium.ttf", "Barlow-SemiBold.ttf", "Barlow-Bold.ttf",
            "BarlowCondensed-Medium.ttf", "BarlowCondensed-SemiBold.ttf", "BarlowCondensed-Bold.ttf"
    };

    private Tipografia() {
    }

    public static void cargar() {
        for (String archivo : ARCHIVOS) {
            try (InputStream fuente = Tipografia.class.getResourceAsStream(RUTA + archivo)) {
                if (fuente == null) {
                    throw new IllegalStateException("Falta la fuente " + RUTA + archivo);
                }
                Font.loadFont(fuente, 14);
            } catch (IOException e) {
                throw new UncheckedIOException("No se pudo leer la fuente " + archivo, e);
            }
        }
    }
}
