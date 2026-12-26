package mx.edu.utch.melo.view;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;

import java.util.Optional;

/** Diálogos simples compartidos por varias pantallas, con el estilo de la app. */
public final class Dialogos {

    private static final String HOJA_ESTILOS = "/mx/edu/utch/melo/styles.css";

    private Dialogos() {
    }

    public static void aviso(String titulo, String mensaje) {
        Alert alerta = crear(Alert.AlertType.WARNING, titulo, mensaje);
        alerta.showAndWait();
    }

    /** Pide confirmar una acción difícil de deshacer; el botón dice exactamente qué va a pasar. */
    public static boolean confirmar(String titulo, String mensaje, String textoAccion) {
        ButtonType accion = new ButtonType(textoAccion, ButtonBar.ButtonData.OK_DONE);
        ButtonType volver = new ButtonType("Volver", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert alerta = crear(Alert.AlertType.CONFIRMATION, titulo, mensaje);
        alerta.getButtonTypes().setAll(volver, accion);
        Optional<ButtonType> respuesta = alerta.showAndWait();
        return respuesta.isPresent() && respuesta.get() == accion;
    }

    private static Alert crear(Alert.AlertType tipo, String titulo, String mensaje) {
        Alert alerta = new Alert(tipo, mensaje);
        alerta.setTitle(titulo);
        alerta.setHeaderText(titulo);
        alerta.getDialogPane().getStylesheets().add(Dialogos.class.getResource(HOJA_ESTILOS).toExternalForm());
        return alerta;
    }
}
