package mx.edu.utch.melo.controller;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.VBox;
import mx.edu.utch.melo.nav.Navigator;
import mx.edu.utch.melo.model.Usuario;
import mx.edu.utch.melo.nav.Pantalla;
import mx.edu.utch.melo.security.ControlAcceso;
import mx.edu.utch.melo.sesion.SesionActual;

import java.util.List;
import java.util.Map;

public class SidebarController {

    /** Antes sin tooltip (ver auditoría UI/UX): es la única forma de volver al Dashboard, sin
     * ningún botón de navegación propio ni etiqueta visible que lo indique. */
    @FXML
    private VBox logoContenedor;

    @FXML
    private Button btnMesas;

    @FXML
    private Button btnMenu;

    @FXML
    private Button btnCocina;

    @FXML
    private Button btnDomicilio;

    @FXML
    private Button btnPedidos;

    @FXML
    private Button btnPersonal;

    @FXML
    private Button btnClientes;

    @FXML
    private Button btnInventario;

    @FXML
    private Button btnReportes;

    @FXML
    private Button btnCaja;

    @FXML
    private Button btnAjustes;

    private final Navigator navigator;

    private List<Button> botonesNav;
    private Map<Pantalla, Button> mapaBotones;

    @FXML
    private Button btnCuentas;
    @FXML
    private Button btnCerrarSesion;
    @FXML
    private Label lblUsuario;
    @FXML
    private Label lblInicial;

    private final SesionActual sesion;

    public SidebarController(Navigator navigator, SesionActual sesion) {
        this.navigator = navigator;
        this.sesion = sesion;
    }

    @FXML
    void initialize() {
        botonesNav = List.of(btnMesas, btnMenu, btnCocina, btnDomicilio,
                btnCuentas, btnPedidos, btnPersonal, btnClientes, btnInventario, btnReportes, btnCaja, btnAjustes);

        mapaBotones = Map.ofEntries(
                Map.entry(Pantalla.MENU, btnMenu),
                Map.entry(Pantalla.CUENTAS, btnCuentas),
                Map.entry(Pantalla.DOMICILIO, btnDomicilio),
                Map.entry(Pantalla.PEDIDOS, btnPedidos),
                Map.entry(Pantalla.PERSONAL, btnPersonal),
                Map.entry(Pantalla.CLIENTES, btnClientes),
                Map.entry(Pantalla.INVENTARIO, btnInventario),
                Map.entry(Pantalla.REPORTES, btnReportes),
                Map.entry(Pantalla.CAJA, btnCaja),
                Map.entry(Pantalla.AJUSTES, btnAjustes)
        );

        btnMenu.setOnAction(e -> navigator.navigateTo(Pantalla.MENU));
        // Cocina no es una pestaña de la app: abre en su propia ventana (ver Navigator.abrirVentana),
        // pensada para correr como un monitor/terminal aparte -- por eso no entra en mapaBotones.
        // Órdenes tampoco es una pestaña: es la ventana emergente de cobro que abre MenuPOSController
        // al presionar "Cobrar Cuenta" (ver Pantalla.ORDENES ahí) -- por eso no tiene botón propio aquí.
        btnCocina.setOnAction(e -> navigator.abrirVentana(Pantalla.COCINA, "melo - Pantalla de Cocina"));
        btnCuentas.setOnAction(e -> navigator.navigateTo(Pantalla.CUENTAS));
        btnDomicilio.setOnAction(e -> navigator.navigateTo(Pantalla.DOMICILIO));
        btnPedidos.setOnAction(e -> navigator.navigateTo(Pantalla.PEDIDOS));
        btnPersonal.setOnAction(e -> navigator.navigateTo(Pantalla.PERSONAL));
        btnClientes.setOnAction(e -> navigator.navigateTo(Pantalla.CLIENTES));
        btnInventario.setOnAction(e -> navigator.navigateTo(Pantalla.INVENTARIO));
        btnReportes.setOnAction(e -> navigator.navigateTo(Pantalla.REPORTES));
        btnCaja.setOnAction(e -> navigator.navigateTo(Pantalla.CAJA));
        btnAjustes.setOnAction(e -> navigator.navigateTo(Pantalla.AJUSTES));

        // Mesas sigue deshabilitado a propósito (ver CLAUDE.md: "no es prioridad ahora").
        deshabilitarProximamente(btnMesas);

        Tooltip.install(logoContenedor, new Tooltip("Ir al Panel Principal"));
        btnCerrarSesion.setTooltip(new Tooltip("Cerrar sesión"));
        ajustarASesion();
    }

    /** Cada empleado ve su nombre y solo lo que su rol puede abrir (la validación real sigue en SceneManager). */
    private void ajustarASesion() {
        if (!sesion.haySesion()) {
            return;
        }
        Usuario usuario = sesion.getUsuarioActivo();
        lblUsuario.setText(usuario.getNombre());
        lblInicial.setText(usuario.getNombre().substring(0, 1).toUpperCase());
        mapaBotones.forEach((pantalla, boton) -> mostrarSegunRol(boton, usuario, pantalla));
        mostrarSegunRol(btnCocina, usuario, Pantalla.COCINA);
    }

    private void mostrarSegunRol(Button boton, Usuario usuario, Pantalla pantalla) {
        boolean permitido = ControlAcceso.puedeAcceder(usuario.getRol(), pantalla);
        boton.setVisible(permitido);
        boton.setManaged(permitido);
    }

    @FXML
    private void onCerrarSesion() {
        navigator.cerrarVentanasSecundarias();
        sesion.cerrarSesion();
        navigator.navigateTo(Pantalla.LOGIN);
    }

    @FXML
    private void onLogoClick() {
        navigator.navigateTo(Pantalla.DASHBOARD);
    }

    /** Ítems de navegación que aún no tienen pantalla propia: se muestran pero no se pueden activar. */
    private void deshabilitarProximamente(Button... botones) {
        for (Button boton : botones) {
            boton.setDisable(true);
            Tooltip.install(boton, new Tooltip("Próximamente"));
        }
    }

    /** Marca la sección activa a partir de la pantalla actual y desmarca el resto. */
    public void activar(Pantalla pantalla) {
        Button botonActivo = mapaBotones.get(pantalla);
        if (botonActivo == null) {
            return;
        }
        for (Button boton : botonesNav) {
            boton.getStyleClass().remove("nav-button-active");
            if (!boton.getStyleClass().contains("nav-button")) {
                boton.getStyleClass().add("nav-button");
            }
        }
        botonActivo.getStyleClass().remove("nav-button");
        botonActivo.getStyleClass().add("nav-button-active");
    }
}
