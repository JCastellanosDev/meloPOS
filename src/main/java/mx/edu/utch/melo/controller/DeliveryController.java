package mx.edu.utch.melo.controller;

import javafx.beans.value.ChangeListener;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import org.kordamp.ikonli.javafx.FontIcon;
import mx.edu.utch.melo.async.Async;
import mx.edu.utch.melo.model.Cliente;
import mx.edu.utch.melo.model.EstadoOrden;
import mx.edu.utch.melo.model.Orden;
import mx.edu.utch.melo.model.TipoOrden;
import mx.edu.utch.melo.nav.Navigator;
import mx.edu.utch.melo.nav.Pantalla;
import mx.edu.utch.melo.service.DeliveryService;
import mx.edu.utch.melo.service.VentaService;
import mx.edu.utch.melo.view.Dialogos;
import mx.edu.utch.melo.sesion.SesionActual;
import mx.edu.utch.melo.util.Dinero;
import mx.edu.utch.melo.util.Folio;
import mx.edu.utch.melo.view.EstadoVacioFactory;

import java.math.BigDecimal;
import java.util.List;

/**
 * Vista de las órdenes de DOMICILIO activas y el cliente/dirección asociados. No crea ni asigna
 * repartidores todavía -- eso requiere una entidad "repartidor" que no existe en el esquema (ver
 * CLAUDE.md); el mapa central sigue sin implementar (mockup ya retirado por separado).
 *
 * Sí abre dos ventanas emergentes por tarjeta, sobre la orden real de esa tarjeta: "Agregar"
 * (MenuPedido, en modo edición -- ver SesionActual.setOrdenAEditar) y "Cobrar" (PaymentPortal,
 * igual que MenuPOSController.onCobrarCuenta para COMEDOR). Por eso, a diferencia de antes, ya no
 * es de solo lectura para navegación (sigue siendo de solo lectura para datos: no inserta ni edita
 * nada directamente, solo prepara SesionActual y delega a las pantallas que sí lo hacen).
 */
public class DeliveryController {

    @FXML
    private BorderPane raiz;

    @FXML
    private FlowPane contenedorPedidos;

    @FXML
    private Label lblTotalPedidos;

    @FXML
    private Label lblSumaTotales;

    @FXML
    private TextField txtBuscarPedido;

    @FXML
    private SidebarController sidebarController;

    private final DeliveryService deliveryService;
    private final VentaService ventaService;
    private final Navigator navigator;
    private final SesionActual sesion;

    /** Último resultado cargado de BD (ver cargarPedidos); el filtro de búsqueda opera sobre esta copia sin volver a consultar. */
    private List<DeliveryService.PedidoActivo> ultimosDatos = List.of();

    /** Ventana enganchada por habilitarRecargarAlRegresarElFoco, y el listener puesto en ella --
     * hay que desenganchar ambos al salir de esta pantalla (ver ese método), porque a diferencia
     * de una ventana emergente, la ventana principal sigue viva después de navegar a otra
     * pestaña -- sin desenganchar, cada visita a Domicilios apilaría un listener más para siempre. */
    private Window ventanaEnganchada;
    private ChangeListener<Boolean> listenerFocoPedidos;

    public DeliveryController(DeliveryService deliveryService, VentaService ventaService, Navigator navigator,
                               SesionActual sesion) {
        this.deliveryService = deliveryService;
        this.ventaService = ventaService;
        this.navigator = navigator;
        this.sesion = sesion;
    }

    @FXML
    void initialize() {
        sidebarController.activar(Pantalla.DOMICILIO);
        txtBuscarPedido.textProperty().addListener((observable, antes, actual) -> aplicarFiltro());
        habilitarRecargarAlRegresarElFoco();
        cargarPedidos();
    }

    /**
     * "Agregar"/"Cobrar" abren una ventana emergente sobre la orden de una tarjeta (ver
     * onAgregarArticulos/onCobrar) -- cuando esa ventana se cierra y esta pantalla recupera el
     * foco, el estado de esa orden ya pudo cambiar (cobrada, con más artículos), así que se
     * recarga la lista. Mismo patrón que
     * PaymentPortalController.habilitarRecogerDescuentoAlRegresarElFoco.
     *
     * Bug real corregido: esta pantalla es una pestaña normal (llega por Navigator.navigateTo),
     * NO una ventana emergente -- la ventana principal ya existe y ya está enfocada desde antes
     * de que esta pantalla se cargue, así que su windowProperty() nunca vuelve a cambiar y el
     * listener de foco nunca llegaba a engancharse (el panel solo se actualizaba si se recargaba
     * la pantalla entera, ej. cambiando de pestaña y regresando). Ahora, si la ventana ya está
     * asignada, engancha el listener de una vez en lugar de esperar un cambio que nunca va a
     * llegar, y se desengancha cuando esta pantalla deja de ser la raíz de la escena (ver
     * SceneManager.navigateTo) para no apilar un listener más en cada visita.
     */
    private void habilitarRecargarAlRegresarElFoco() {
        raiz.sceneProperty().addListener((obsScene, escenaAnterior, escenaNueva) -> {
            if (escenaNueva == null) {
                desengancharRecargaAlFoco();
                return;
            }
            Window ventanaYaAsignada = escenaNueva.getWindow();
            if (ventanaYaAsignada != null) {
                engancharRecargaAlFoco(ventanaYaAsignada);
                return;
            }
            escenaNueva.windowProperty().addListener((obsWindow, ventanaAnterior, ventanaNueva) -> {
                if (ventanaNueva != null) {
                    engancharRecargaAlFoco(ventanaNueva);
                }
            });
        });
    }

    private void engancharRecargaAlFoco(Window ventana) {
        listenerFocoPedidos = (obsFoco, antes, tieneFoco) -> {
            if (tieneFoco) {
                cargarPedidos();
            }
        };
        ventana.focusedProperty().addListener(listenerFocoPedidos);
        ventanaEnganchada = ventana;
    }

    private void desengancharRecargaAlFoco() {
        if (ventanaEnganchada != null && listenerFocoPedidos != null) {
            ventanaEnganchada.focusedProperty().removeListener(listenerFocoPedidos);
        }
        ventanaEnganchada = null;
        listenerFocoPedidos = null;
    }

    /** Refresco manual (ver DeliveryView.fxml) -- antes el botón no tenía fx:id ni onAction. */
    @FXML
    void onActualizar() {
        cargarPedidos();
    }

    private void cargarPedidos() {
        Async.ejecutar(
                this::construirDatosPedidos,
                this::renderizarPedidos,
                error -> mostrarErrorCarga()
        );
    }

    /** Se ejecuta en un hilo aparte (ver Async): la consulta agregada vive en DeliveryService, la UI se arma después. */
    private List<DeliveryService.PedidoActivo> construirDatosPedidos() {
        return deliveryService.obtenerPedidosActivos(TipoOrden.DOMICILIO);
    }

    private void renderizarPedidos(List<DeliveryService.PedidoActivo> datos) {
        ultimosDatos = datos;
        // Las estadísticas siempre reflejan TODOS los pedidos activos, no solo lo que el filtro
        // de búsqueda deja visible -- solo la lista de tarjetas se acota (ver aplicarFiltro).
        actualizarEstadisticas(datos);
        aplicarFiltro();
    }

    /** Filtra ultimosDatos por # de pedido (ver txtBuscarPedido) sin volver a consultar la base de datos. */
    private void aplicarFiltro() {
        String filtro = txtBuscarPedido.getText();
        List<DeliveryService.PedidoActivo> visibles = (filtro == null || filtro.isBlank())
                ? ultimosDatos
                : ultimosDatos.stream()
                        .filter(dato -> String.valueOf(dato.orden().getId()).contains(filtro.trim().toLowerCase()))
                        .toList();

        if (visibles.isEmpty()) {
            mostrarMensaje(ultimosDatos.isEmpty()
                    ? "No hay pedidos a domicilio activos."
                    : "Ningún pedido activo coincide con esa búsqueda.");
            return;
        }
        contenedorPedidos.getChildren().setAll(visibles.stream().map(this::construirTarjetaPedido).toList());
    }

    /** Estadísticas con datos reales ya disponibles -- nada de tiempos de entrega ni repartidores (ver CLAUDE.md). */
    private void actualizarEstadisticas(List<DeliveryService.PedidoActivo> datos) {
        lblTotalPedidos.setText(String.valueOf(datos.size()));
        BigDecimal sumaTotales = datos.stream()
                .map(dato -> dato.orden().getTotal())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        lblSumaTotales.setText(Dinero.formatear(sumaTotales));
    }

    private VBox construirTarjetaPedido(DeliveryService.PedidoActivo dato) {
        Orden orden = dato.orden();
        Cliente cliente = dato.cliente();

        Label lblCliente = new Label(cliente == null ? "Sin registrar" : cliente.getNombre());
        lblCliente.getStyleClass().add("text-body-strong");
        lblCliente.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(lblCliente, Priority.ALWAYS);

        Label lblEstado = new Label(descripcionEstado(orden.getEstado()));
        lblEstado.getStyleClass().addAll(claseBadgeEstado(orden.getEstado()).split(" "));
        lblEstado.setMinWidth(Label.USE_PREF_SIZE);

        HBox encabezado = new HBox(8, lblCliente, lblEstado);
        encabezado.setAlignment(Pos.CENTER_LEFT);

        Label lblFolio = new Label("Pedido #" + Folio.corto(orden.getId()));
        lblFolio.getStyleClass().add("text-muted");

        FontIcon lblIcono = new FontIcon("mdi2m-map-marker-outline");
        lblIcono.getStyleClass().add("text-muted");
        Label lblDireccion = new Label(cliente == null ? "Dirección no registrada" : cliente.getDireccion());
        lblDireccion.getStyleClass().add("text-muted");
        lblDireccion.setWrapText(true);
        HBox filaDireccion = new HBox(6, lblIcono, lblDireccion);
        filaDireccion.setAlignment(Pos.CENTER_LEFT);

        Label lblTotal = new Label(Dinero.formatear(orden.getTotal()));
        lblTotal.getStyleClass().add("text-price");

        Button btnAgregar = new Button("Agregar", new FontIcon("mdi2p-plus-circle-outline"));
        btnAgregar.getStyleClass().add("btn-card-action");
        btnAgregar.setOnAction(evento -> onAgregarArticulos(orden));

        Button btnCobrar = new Button("Cobrar", new FontIcon("mdi2c-cash"));
        btnCobrar.getStyleClass().add("btn-card-action-accent");
        btnCobrar.setOnAction(evento -> onCobrar(orden));

        Region espaciador = new Region();
        HBox.setHgrow(espaciador, Priority.ALWAYS);
        Button btnCancelar = new Button(null, new FontIcon("mdi2c-close-circle-outline"));
        btnCancelar.getStyleClass().add("btn-icon-danger-sm");
        btnCancelar.setTooltip(new Tooltip("Cancelar pedido"));
        btnCancelar.setOnAction(evento -> onCancelarPedido(orden));

        HBox filaInferior = new HBox(8, lblTotal, espaciador, btnCancelar, btnAgregar, btnCobrar);
        filaInferior.setAlignment(Pos.CENTER_LEFT);

        VBox tarjeta = new VBox(8, encabezado, lblFolio, filaDireccion, filaInferior);
        tarjeta.getStyleClass().add("order-card");
        tarjeta.setPrefWidth(340);
        VBox.setMargin(tarjeta, new Insets(0));
        return tarjeta;
    }

    private void onCancelarPedido(Orden orden) {
        String folio = Folio.corto(orden.getId());
        if (!Dialogos.confirmar("Cancelar pedido #" + folio, "Los artículos regresan al inventario.", "Cancelar pedido")) {
            return;
        }
        Async.ejecutar(
                () -> ventaService.cancelarOrden(sesion.getUsuarioActivo().getRol(), orden.getId()),
                cancelada -> cargarPedidos(),
                error -> {
                    Dialogos.aviso("No se pudo cancelar", "El pedido #" + folio + " ya no se puede cancelar.");
                    cargarPedidos();
                }
        );
    }

    /** Reabre MenuPedido en modo edición sobre esta orden (ver SesionActual.setOrdenAEditar, VentaService.agregarArticulos). */
    private void onAgregarArticulos(Orden orden) {
        sesion.setOrdenAEditar(orden.getId());
        navigator.abrirVentana(Pantalla.MENU_PEDIDO, "melo - Agregar al Pedido");
    }

    /** Abre el cobro para esta orden -- mismo patrón que MenuPOSController.onCobrarCuenta para COMEDOR. */
    private void onCobrar(Orden orden) {
        sesion.setOrdenEnProceso(orden.getId());
        navigator.abrirVentana(Pantalla.ORDENES, "melo - Cobrar");
    }

    /**
     * Sin el prefijo "●" que llevaba antes: ahora que la insignia sí se pinta con su color real
     * (ver claseBadgeEstado -- el .add() anterior insertaba "badge badge-x" como un solo token de
     * styleClass, que JavaFX nunca separa en dos clases CSS, así que la insignia se veía sin fondo
     * ni color), el punto de texto quedaba redundante con el propio color de fondo de la insignia
     * y además es el único lugar de la app que simula un estado así en vez de usar el lenguaje de
     * insignias que ya usa el resto de las pantallas (ver auditoría UI/UX, "unificar").
     */
    private String descripcionEstado(EstadoOrden estado) {
        return switch (estado) {
            case PENDIENTE -> "Pendiente";
            case EN_PREPARACION -> "En Preparación";
            case LISTA -> "Lista para Recoger";
            case ENTREGADA -> "Entregada";
            case PAGADA, CANCELADA -> estado.name();
        };
    }

    private String claseBadgeEstado(EstadoOrden estado) {
        return switch (estado) {
            case LISTA, ENTREGADA -> "badge badge-success";
            case EN_PREPARACION -> "badge badge-accent";
            default -> "badge badge-muted";
        };
    }

    private void mostrarMensaje(String mensaje) {
        contenedorPedidos.getChildren().setAll(EstadoVacioFactory.crear("mdi2t-truck-delivery-outline", mensaje, 420));
    }

    private void mostrarErrorCarga() {
        ultimosDatos = List.of();
        lblTotalPedidos.setText("—");
        lblSumaTotales.setText("—");
        Label etiqueta = new Label("No se pudieron cargar los pedidos. Revisa la conexión con la base de datos.");
        etiqueta.getStyleClass().add("form-error");
        contenedorPedidos.getChildren().setAll(etiqueta);
    }
}
