package mx.edu.utch.melo.controller;

import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import mx.edu.utch.melo.async.Async;
import mx.edu.utch.melo.config.Configuracion;
import mx.edu.utch.melo.model.Usuario;
import mx.edu.utch.melo.nav.Navigator;
import mx.edu.utch.melo.nav.Pantalla;
import mx.edu.utch.melo.security.PinBloqueadoException;
import mx.edu.utch.melo.service.UsuarioService;
import mx.edu.utch.melo.sesion.SesionActual;

import java.util.Optional;

/**
 * Entrada a la app. Si alguien entra con el PIN de fábrica, esta misma pantalla pide uno nuevo antes
 * de dejarlo pasar. La sucursal de la terminal sale de {@code sucursal.id} en .env (por defecto 1).
 */
public class LoginController {

    private static final int LARGO_MAXIMO_PIN = 6;

    @FXML
    private Node raiz;
    @FXML
    private Label lblTitulo;
    @FXML
    private Label lblInstruccion;
    @FXML
    private Label lblPin;
    @FXML
    private Label lblError;
    @FXML
    private Button btnConfirmar;

    private final Navigator navigator;
    private final UsuarioService usuarioService;
    private final SesionActual sesion;
    private final StringBuilder pin = new StringBuilder();

    /** Quien entró con el PIN de fábrica y debe elegir otro; null mientras se pide el PIN normal. */
    private Usuario usuarioPorActualizar;

    public LoginController(Navigator navigator, UsuarioService usuarioService, SesionActual sesion) {
        this.navigator = navigator;
        this.usuarioService = usuarioService;
        this.sesion = sesion;
    }

    @FXML
    void initialize() {
        raiz.addEventFilter(KeyEvent.KEY_PRESSED, this::onTeclaFisica);
        raiz.sceneProperty().addListener((observable, antes, escena) -> {
            if (escena != null) {
                Platform.runLater(raiz::requestFocus);
            }
        });
    }

    private void onTeclaFisica(KeyEvent evento) {
        if (evento.getCode().isDigitKey() && !evento.getText().isBlank()) {
            agregarDigito(evento.getText());
            evento.consume();
        } else if (evento.getCode() == KeyCode.BACK_SPACE) {
            onBorrar();
            evento.consume();
        } else if (evento.getCode() == KeyCode.ENTER) {
            onConfirmar();
            evento.consume();
        }
    }

    @FXML
    void onTecla(ActionEvent evento) {
        agregarDigito(((Button) evento.getSource()).getText());
    }

    private void agregarDigito(String digito) {
        if (pin.length() < LARGO_MAXIMO_PIN) {
            pin.append(digito);
            actualizarPin();
        }
    }

    @FXML
    void onBorrar() {
        if (!pin.isEmpty()) {
            pin.deleteCharAt(pin.length() - 1);
            actualizarPin();
        }
    }

    private void actualizarPin() {
        lblPin.setText(pin.isEmpty() ? "—" : "• ".repeat(pin.length()).stripTrailing());
        btnConfirmar.setDisable(pin.isEmpty());
    }

    @FXML
    void onConfirmar() {
        if (pin.isEmpty() || btnConfirmar.isDisable()) {
            return;
        }
        ocultarError();
        btnConfirmar.setDisable(true);
        String capturado = pin.toString();
        if (usuarioPorActualizar != null) {
            guardarPinNuevo(capturado);
        } else {
            autenticar(capturado);
        }
    }

    private void autenticar(String capturado) {
        int sucursalId = sucursalDeLaTerminal();
        Async.ejecutar(
                () -> usuarioService.autenticarPorPin(sucursalId, capturado),
                resultado -> procesarAutenticacion(resultado, capturado),
                error -> fallar(error instanceof PinBloqueadoException bloqueado
                        ? bloqueado.getMessage()
                        : "No hay conexión con la base de datos. Revisa que MySQL esté encendido y los datos de tu archivo .env.")
        );
    }

    private void procesarAutenticacion(Optional<Usuario> resultado, String capturado) {
        if (resultado.isEmpty()) {
            fallar("PIN incorrecto.");
            return;
        }
        if (usuarioService.esPinDeFabrica(capturado)) {
            pedirPinNuevo(resultado.get());
            return;
        }
        entrar(resultado.get());
    }

    private void pedirPinNuevo(Usuario usuario) {
        usuarioPorActualizar = usuario;
        lblTitulo.setText("Crea tu PIN");
        lblInstruccion.setText("El PIN 0000 es de fábrica. Elige uno propio de 4 a 6 números.");
        pin.setLength(0);
        actualizarPin();
    }

    private void guardarPinNuevo(String capturado) {
        Usuario usuario = usuarioPorActualizar;
        Async.ejecutar(
                () -> {
                    usuarioService.cambiarPinPropio(usuario, capturado);
                    return usuario;
                },
                this::entrar,
                error -> fallar(error instanceof UsuarioService.PinInvalidoException
                        ? error.getMessage()
                        : error instanceof UsuarioService.PinDuplicadoException
                        ? "Ese PIN ya lo usa otra persona. Elige otro."
                        : "No se pudo guardar el PIN. Intenta de nuevo.")
        );
    }

    private void entrar(Usuario usuario) {
        sesion.iniciarSesion(usuario);
        navigator.navigateTo(Pantalla.DASHBOARD);
    }

    private void fallar(String mensaje) {
        pin.setLength(0);
        actualizarPin();
        lblError.setText(mensaje);
        lblError.setVisible(true);
        lblError.setManaged(true);
    }

    private void ocultarError() {
        lblError.setVisible(false);
        lblError.setManaged(false);
    }

    @FXML
    void onSalir() {
        Platform.exit();
    }

    private int sucursalDeLaTerminal() {
        return Integer.parseInt(Configuracion.obtener("sucursal.id", "1").trim());
    }
}
