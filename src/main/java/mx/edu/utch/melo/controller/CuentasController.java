package mx.edu.utch.melo.controller;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import mx.edu.utch.melo.async.Async;
import mx.edu.utch.melo.dao.OrdenDAO;
import mx.edu.utch.melo.model.EstadoOrden;
import mx.edu.utch.melo.model.Orden;
import mx.edu.utch.melo.model.TipoOrden;
import mx.edu.utch.melo.nav.Navigator;
import mx.edu.utch.melo.nav.Pantalla;
import mx.edu.utch.melo.service.VentaService;
import mx.edu.utch.melo.sesion.SesionActual;
import mx.edu.utch.melo.util.Dinero;
import mx.edu.utch.melo.util.Folio;
import mx.edu.utch.melo.view.Dialogos;
import mx.edu.utch.melo.view.EstadoVacioFactory;
import org.kordamp.ikonli.javafx.FontIcon;

import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;

/**
 * Cuentas de comedor y para llevar que siguen sin cobrar: las que un mesero mandó a caja y las de
 * una ventana de cobro que se cerró sin pagar. Sin esta pantalla esas órdenes quedaban perdidas,
 * con su stock apartado.
 */
public class CuentasController {

    private static final Duration PERIODO_RECARGA = Duration.seconds(5);
    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("HH:mm");

    @FXML
    private BorderPane raiz;
    @FXML
    private VBox listaCuentas;
    @FXML
    private Label lblTotalCuentas;
    @FXML
    private SidebarController sidebarController;

    private final OrdenDAO ordenDAO;
    private final VentaService ventaService;
    private final Navigator navigator;
    private final SesionActual sesion;

    public CuentasController(OrdenDAO ordenDAO, VentaService ventaService, Navigator navigator, SesionActual sesion) {
        this.ordenDAO = ordenDAO;
        this.ventaService = ventaService;
        this.navigator = navigator;
        this.sesion = sesion;
    }

    @FXML
    void initialize() {
        sidebarController.activar(Pantalla.CUENTAS);
        cargarCuentas();
        Timeline recarga = new Timeline();
        recarga.setCycleCount(Animation.INDEFINITE);
        recarga.getKeyFrames().add(new KeyFrame(PERIODO_RECARGA, evento -> {
            if (raiz.getScene() == null) {
                recarga.stop();
            } else {
                cargarCuentas();
            }
        }));
        recarga.play();
    }

    private void cargarCuentas() {
        Async.ejecutar(
                () -> ordenDAO.obtenerPorEstado(EstadoOrden.PENDIENTE),
                this::renderizar,
                error -> mostrarError()
        );
    }

    private void renderizar(List<Orden> ordenes) {
        lblTotalCuentas.setText(ordenes.size() == 1 ? "1 cuenta" : ordenes.size() + " cuentas");
        if (ordenes.isEmpty()) {
            listaCuentas.getChildren().setAll(EstadoVacioFactory.crear(
                    "mdi2c-check-circle-outline", "No hay cuentas por cobrar.", 400));
            return;
        }
        listaCuentas.getChildren().setAll(ordenes.stream()
                .sorted(Comparator.comparing(Orden::getFechaCreacion))
                .map(this::construirFila)
                .toList());
    }

    private Node construirFila(Orden orden) {
        Label lblFolio = new Label("Cuenta #" + Folio.corto(orden.getId()));
        lblFolio.getStyleClass().add("text-body-strong");
        Label lblDetalle = new Label((orden.getTipoOrden() == TipoOrden.PARA_LLEVAR ? "Para llevar" : "Comedor")
                + ", " + orden.getFechaCreacion().format(FORMATO_HORA));
        lblDetalle.getStyleClass().add("text-muted");
        VBox columna = new VBox(4, lblFolio, lblDetalle);
        HBox.setHgrow(columna, Priority.ALWAYS);

        Label lblTotal = new Label(Dinero.formatear(orden.getTotal()));
        lblTotal.getStyleClass().add("text-price");
        lblTotal.setMinWidth(Label.USE_PREF_SIZE);

        Button btnCancelar = new Button(null, new FontIcon("mdi2c-close-circle-outline"));
        btnCancelar.getStyleClass().add("btn-icon-danger");
        btnCancelar.setTooltip(new Tooltip("Cancelar cuenta"));
        btnCancelar.setOnAction(evento -> onCancelar(orden));

        Button btnCobrar = new Button("Cobrar", new FontIcon("mdi2c-cash"));
        btnCobrar.getStyleClass().add("btn-card-action-accent");
        btnCobrar.setOnAction(evento -> onCobrar(orden));

        HBox fila = new HBox(14, columna, lblTotal, btnCancelar, btnCobrar);
        fila.setAlignment(Pos.CENTER_LEFT);
        fila.getStyleClass().add("order-card");
        return fila;
    }

    private void onCobrar(Orden orden) {
        sesion.setOrdenEnProceso(orden.getId());
        navigator.abrirVentana(Pantalla.ORDENES, "melo - Cobrar");
    }

    private void onCancelar(Orden orden) {
        String folio = Folio.corto(orden.getId());
        if (!Dialogos.confirmar("Cancelar cuenta #" + folio, "Los artículos regresan al inventario.", "Cancelar cuenta")) {
            return;
        }
        Async.ejecutar(
                () -> ventaService.cancelarOrden(sesion.getUsuarioActivo().getRol(), orden.getId()),
                cancelada -> cargarCuentas(),
                error -> {
                    Dialogos.aviso("No se pudo cancelar", "La cuenta #" + folio + " ya no se puede cancelar.");
                    cargarCuentas();
                }
        );
    }

    private void mostrarError() {
        Label etiqueta = new Label("No se pudieron cargar las cuentas. Revisa la conexión con la base de datos.");
        etiqueta.getStyleClass().add("form-error");
        listaCuentas.getChildren().setAll(etiqueta);
    }
}
