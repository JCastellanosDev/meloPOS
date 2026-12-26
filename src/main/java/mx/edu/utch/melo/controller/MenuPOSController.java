package mx.edu.utch.melo.controller;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import mx.edu.utch.melo.async.Async;
import mx.edu.utch.melo.model.Categoria;
import mx.edu.utch.melo.model.ItemOrden;
import mx.edu.utch.melo.model.Producto;
import mx.edu.utch.melo.model.Sucursal;
import mx.edu.utch.melo.nav.Navigator;
import mx.edu.utch.melo.util.Folio;
import mx.edu.utch.melo.model.TipoOrden;
import mx.edu.utch.melo.nav.Pantalla;
import mx.edu.utch.melo.security.ControlAcceso;
import mx.edu.utch.melo.service.CategoriaService;
import mx.edu.utch.melo.service.ProductoService;
import mx.edu.utch.melo.service.SucursalService;
import mx.edu.utch.melo.service.VentaService;
import mx.edu.utch.melo.sesion.SesionActual;
import mx.edu.utch.melo.util.Dinero;
import mx.edu.utch.melo.util.Totales;
import mx.edu.utch.melo.view.FilaArticuloFactory;
import mx.edu.utch.melo.view.TarjetaProductoFactory;
import org.kordamp.ikonli.javafx.FontIcon;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public class MenuPOSController {

    private static final DateTimeFormatter FORMATO_FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy · HH:mm");

    /** Contenedor dinámico: se llena en tiempo de ejecución con las tarjetas de platillos leídas de la base de datos. */
    @FXML
    private FlowPane contenedorMenu;

    /** Contenedor dinámico: se llena con un botón por categoría real (ver AjustesController), más "Todos". */
    @FXML
    private HBox filaCategorias;

    /** Antes decorativo, sin fx:id ni filtrar nada (ver auditoría UI/UX). */
    @FXML
    private TextField txtBuscarProducto;

    @FXML
    private Label lblNumeroOrden;

    @FXML
    private Label lblSucursal;

    @FXML
    private Label lblTelefonoSucursal;

    @FXML
    private Label lblFechaHora;

    @FXML
    private Label lblCajero;

    @FXML
    private VBox listaArticulos;

    @FXML
    private Label lblSubtotal;

    @FXML
    private HBox filaIva;

    @FXML
    private Label lblIva;

    @FXML
    private Label lblTotal;

    @FXML
    private Label lblErrorCobro;

    @FXML
    private Button btnCobrar;

    @FXML
    private Button btnEnEspera;

    @FXML
    private FlowPane filaPedidosEnEspera;

    @FXML
    private SidebarController sidebarController;

    private final Navigator navigator;
    private final ProductoService productoService;
    private final CategoriaService categoriaService;
    private final VentaService ventaService;
    private final SucursalService sucursalService;
    private final SesionActual sesion;

    /** Carrito en memoria de la mesa activa. Se persiste solo hasta que se cobra (ver onCobrarCuenta). */
    private final ObservableList<ItemOrden> articulos = FXCollections.observableArrayList();

    /** Si la sucursal activa cobra IVA (ver Sucursal.isAplicaIva); se resuelve al cargar la pantalla. */
    private boolean aplicaIva = true;

    /** Folio local de la orden que se está armando ahora mismo -- puramente un contador de esta
     * sesión de caja (como el ticket de un mostrador), independiente del id real de la orden en
     * base de datos. Antes se sincronizaba con OrdenDAO.siguienteNumeroOrden (MAX(id)+1), pero
     * ordenes.id ahora es un UUID (ver Modo Offline, db/schema.sql): no se puede prever ni
     * mostrar como número, así que este folio ya no tiene ninguna relación con el id real -- solo
     * cuenta cuántas órdenes ha armado esta terminal desde que se abrió esta pantalla. */
    private int numeroOrdenActual = 1;

    /** Comer aquí o para llevar: los dos se cobran antes de preparar (ver VentaService.crearOrdenMostrador). */
    private TipoOrden canalSeleccionado = TipoOrden.COMEDOR;

    @FXML
    private Button btnComerAqui;
    @FXML
    private Button btnParaLlevar;

    /** Carritos pausados con "Poner en Espera" mientras el cliente decide; ninguno toca la base de datos todavía. */
    private final ObservableList<PedidoEnEspera> pedidosEnEspera = FXCollections.observableArrayList();

    /** Todos los productos activos cargados de la sucursal, sin filtrar -- la categoría solo filtra en memoria. */
    private List<Producto> todosLosProductos = List.of();

    /** Categorías reales cargadas (ver AjustesController, donde se crean); "Todos" no es una fila de esta lista. */
    private List<Categoria> categoriasCargadas = List.of();

    /** null = "Todos"; si no, solo se muestran productos de esta categoría (ver onSeleccionarCategoria). */
    private Integer categoriaSeleccionadaId;

    public MenuPOSController(Navigator navigator, ProductoService productoService, CategoriaService categoriaService,
                              VentaService ventaService, SucursalService sucursalService, SesionActual sesion) {
        this.navigator = navigator;
        this.productoService = productoService;
        this.categoriaService = categoriaService;
        this.ventaService = ventaService;
        this.sucursalService = sucursalService;
        this.sesion = sesion;
    }

    @FXML
    void initialize() {
        sidebarController.activar(Pantalla.MENU);
        actualizarTotales();
        seleccionarCanal(TipoOrden.COMEDOR);
        if (sesion.haySesion() && !puedeCobrar()) {
            btnCobrar.setText("Enviar a Caja");
        }
        // Filtra en memoria sobre todosLosProductos, ya cargados -- mismo patrón que
        // DeliveryController.aplicarFiltro (ver renderizarMenu), no vuelve a consultar la BD.
        txtBuscarProducto.textProperty().addListener((observable, antes, actual) -> renderizarMenu());
        cargarDatosIniciales();
    }

    private void cargarDatosIniciales() {
        Async.ejecutar(
                this::construirDatosIniciales,
                this::renderizarDatosIniciales,
                error -> mostrarErrorEnMenu("No se pudo cargar el menú. Revisa la conexión con la base de datos.")
        );
    }

    /** Se ejecuta en un hilo aparte (ver Async): productos, categorías, sucursal y cajero, juntos. */
    private DatosIniciales construirDatosIniciales() {
        int sucursalId = sesion.getSucursalActivaId();
        List<Producto> productos = productoService.obtenerMenuActivo(sesion.getSucursalActivaId());
        List<Categoria> categorias = categoriaService.obtenerTodos();
        Sucursal sucursal = sucursalService.obtenerPorIdOpcional(sucursalId).orElse(null);
        boolean iva = sucursal == null || sucursal.isAplicaIva();
        String nombreCajero = sesion.getUsuarioActivo().getNombre();
        return new DatosIniciales(productos, categorias, sucursal, iva, nombreCajero, LocalDateTime.now());
    }

    private void renderizarDatosIniciales(DatosIniciales datos) {
        this.aplicaIva = datos.aplicaIva();
        this.todosLosProductos = datos.productos();
        this.categoriasCargadas = datos.categorias();
        mostrarNumeroOrden(numeroOrdenActual);
        lblCajero.setText("Cajero: " + datos.nombreCajero());
        lblFechaHora.setText(datos.fechaHora().format(FORMATO_FECHA_HORA));
        Sucursal sucursal = datos.sucursal();
        lblSucursal.setText(sucursal == null ? "—" : sucursal.getNombre());
        lblTelefonoSucursal.setText(sucursal == null || sucursal.getTelefono() == null || sucursal.getTelefono().isBlank()
                ? "—" : sucursal.getTelefono());
        renderizarCategorias();
        renderizarMenu();
        actualizarTotales();
    }

    private void mostrarNumeroOrden(int numero) {
        this.numeroOrdenActual = numero;
        lblNumeroOrden.setText("Orden #" + numero);
    }

    /** "Todos" + un botón por cada categoría real (ver CLAUDE.md/Ajustes: las categorías las crea el propio usuario). */
    private void renderizarCategorias() {
        List<Button> botones = new ArrayList<>();
        botones.add(construirBotonCategoria("Todos", null));
        for (Categoria categoria : categoriasCargadas) {
            botones.add(construirBotonCategoria(categoria.getNombre(), categoria.getId()));
        }
        filaCategorias.getChildren().setAll(botones);
    }

    private Button construirBotonCategoria(String texto, Integer categoriaId) {
        boolean activo = Objects.equals(categoriaId, categoriaSeleccionadaId);
        Button boton = new Button(texto);
        boton.getStyleClass().add(activo ? "tab-item-active" : "tab-item");
        boton.setOnAction(e -> onSeleccionarCategoria(categoriaId));
        return boton;
    }

    private void onSeleccionarCategoria(Integer categoriaId) {
        if (Objects.equals(categoriaId, categoriaSeleccionadaId)) {
            return;
        }
        categoriaSeleccionadaId = categoriaId;
        renderizarCategorias();
        renderizarMenu();
    }

    private void renderizarMenu() {
        List<Producto> productos = categoriaSeleccionadaId == null
                ? todosLosProductos
                : todosLosProductos.stream().filter(p -> p.getCategoriaId() == categoriaSeleccionadaId).toList();

        String filtroTexto = txtBuscarProducto.getText();
        if (filtroTexto != null && !filtroTexto.isBlank()) {
            String normalizado = filtroTexto.trim().toLowerCase(Locale.forLanguageTag("es-MX"));
            productos = productos.stream()
                    .filter(p -> p.getNombre().toLowerCase(Locale.forLanguageTag("es-MX")).contains(normalizado))
                    .toList();
        }

        if (productos.isEmpty()) {
            mostrarErrorEnMenu(todosLosProductos.isEmpty()
                    ? "Todavía no hay platillos activos en esta sucursal."
                    : "Ningún platillo coincide con la búsqueda o la categoría.");
            return;
        }
        contenedorMenu.getChildren().setAll(productos.stream()
                .map(producto -> TarjetaProductoFactory.crear(producto, () -> agregarAlCarrito(producto)))
                .toList());
    }

    private void mostrarErrorEnMenu(String mensaje) {
        Label etiqueta = new Label(mensaje);
        etiqueta.getStyleClass().add("form-error");
        contenedorMenu.getChildren().setAll(etiqueta);
    }

    private void agregarAlCarrito(Producto producto) {
        for (ItemOrden item : articulos) {
            if (item.getProductoId() == producto.getId()) {
                item.cantidadProperty().set(item.getCantidad() + 1);
                renderizarArticulos();
                return;
            }
        }
        articulos.add(new ItemOrden(producto.getId(), producto.getNombre(), producto.getPrecio(), 1));
        renderizarArticulos();
    }

    private void renderizarArticulos() {
        listaArticulos.getChildren().setAll(articulos.stream()
                .map(item -> FilaArticuloFactory.crear(
                        item,
                        delta -> cambiarCantidad(item, delta),
                        () -> eliminarArticulo(item)))
                .toList());
        actualizarTotales();
    }

    private void cambiarCantidad(ItemOrden item, int delta) {
        int nuevaCantidad = item.getCantidad() + delta;
        if (nuevaCantidad < 1) {
            return;
        }
        item.cantidadProperty().set(nuevaCantidad);
        renderizarArticulos();
    }

    private void eliminarArticulo(ItemOrden item) {
        articulos.remove(item);
        renderizarArticulos();
    }

    private void actualizarTotales() {
        BigDecimal subtotal = Totales.subtotal(articulos);
        BigDecimal iva = Totales.iva(subtotal, aplicaIva);
        BigDecimal total = Totales.total(subtotal, aplicaIva);
        lblSubtotal.setText(Dinero.formatear(subtotal));
        lblIva.setText(Dinero.formatear(iva));
        lblTotal.setText(Dinero.formatear(total));
        filaIva.setVisible(aplicaIva);
        filaIva.setManaged(aplicaIva);
        btnCobrar.setDisable(articulos.isEmpty());
        btnEnEspera.setDisable(articulos.isEmpty());
    }

    @FXML
    void onCobrarCuenta() {
        if (articulos.isEmpty()) {
            return;
        }
        ocultarErrorCobro();

        boolean abrirCobro = puedeCobrar();
        TipoOrden canal = canalSeleccionado;

        btnCobrar.setDisable(true);
        List<ItemOrden> copiaArticulos = List.copyOf(articulos);
        boolean cobrarIva = aplicaIva;

        Async.ejecutar(
                () -> ventaService.crearOrdenMostrador(canal, sesion.getUsuarioActivo().getId(), copiaArticulos, cobrarIva),
                ordenCreada -> {
                    articulos.clear();
                    renderizarArticulos();
                    // El folio local (ver numeroOrdenActual) ya no se deriva del id real de la
                    // orden -- ordenes.id es un UUID desde Modo Offline, no un número que se
                    // pueda prever ni mostrar. Solo avanza el contador de esta terminal.
                    int folioSiguiente = numeroOrdenActual + 1;
                    mostrarNumeroOrden(folioSiguiente);
                    if (!abrirCobro) {
                        // El mesero no cobra: la cuenta queda en Cuentas para el cajero.
                        mostrarAvisoCobro("Cuenta #" + Folio.corto(ordenCreada.getId()) + " enviada a caja.");
                        return;
                    }
                    sesion.setOrdenEnProceso(ordenCreada.getId());
                    // El cobro es una ventana emergente (ver Pantalla.ORDENES), no una pestaña:
                    // el Menú se queda abierto detrás, ya con el carrito vacío.
                    // La orden ya se creó y guardó en la sesión aunque abrirVentana falle abajo:
                    // no se revierte, pero al menos el usuario ve por qué no se abrió el cobro.
                    try {
                        navigator.abrirVentana(Pantalla.ORDENES, "melo - Cobrar");
                    } catch (RuntimeException fallaNavegacion) {
                        mostrarErrorCobro("La orden #" + folioSiguiente
                                + " se guardó, pero no se pudo abrir la ventana de cobro.");
                    } finally {
                        btnCobrar.setDisable(articulos.isEmpty());
                    }
                },
                error -> {
                    btnCobrar.setDisable(false);
                    mostrarErrorCobro("No se pudo crear la orden. Intenta de nuevo.");
                }
        );
    }

    private boolean puedeCobrar() {
        return ControlAcceso.puedeAcceder(sesion.getUsuarioActivo().getRol(), Pantalla.ORDENES);
    }

    @FXML
    void onComerAqui() {
        seleccionarCanal(TipoOrden.COMEDOR);
    }

    @FXML
    void onParaLlevar() {
        seleccionarCanal(TipoOrden.PARA_LLEVAR);
    }

    private void seleccionarCanal(TipoOrden canal) {
        canalSeleccionado = canal;
        marcarCanal(btnComerAqui, canal == TipoOrden.COMEDOR);
        marcarCanal(btnParaLlevar, canal == TipoOrden.PARA_LLEVAR);
    }

    private void marcarCanal(Button boton, boolean activo) {
        boton.getStyleClass().setAll("button", activo ? "tab-item-active" : "tab-item");
    }

    /** Pausa el carrito actual (ej. el cliente todavía no decide) y deja la pantalla libre para tomar otro pedido. */
    @FXML
    void onPonerEnEspera() {
        if (articulos.isEmpty()) {
            return;
        }
        pedidosEnEspera.add(new PedidoEnEspera(numeroOrdenActual, List.copyOf(articulos)));
        articulos.clear();
        renderizarArticulos();
        mostrarNumeroOrden(numeroOrdenActual + 1);
        renderizarPedidosEnEspera();
    }

    /** Retoma un carrito en espera; si ya había uno activo (sin cobrar), ese pasa a la lista de espera. */
    private void onResumirPedido(PedidoEnEspera pedido) {
        if (!articulos.isEmpty()) {
            pedidosEnEspera.add(new PedidoEnEspera(numeroOrdenActual, List.copyOf(articulos)));
        }
        pedidosEnEspera.remove(pedido);
        articulos.setAll(pedido.articulos());
        mostrarNumeroOrden(pedido.numeroOrden());
        renderizarArticulos();
        renderizarPedidosEnEspera();
    }

    private void renderizarPedidosEnEspera() {
        filaPedidosEnEspera.getChildren().setAll(pedidosEnEspera.stream()
                .map(this::construirChipEnEspera)
                .toList());
        filaPedidosEnEspera.setVisible(!pedidosEnEspera.isEmpty());
        filaPedidosEnEspera.setManaged(!pedidosEnEspera.isEmpty());
    }

    private Button construirChipEnEspera(PedidoEnEspera pedido) {
        Button chip = new Button("Orden #" + pedido.numeroOrden() + "  ·  " + pedido.articulos().size() + " art.");
        chip.setGraphic(new FontIcon("mdi2c-clock-outline"));
        chip.setGraphicTextGap(6);
        chip.getStyleClass().add("pill-button");
        chip.setOnAction(e -> onResumirPedido(pedido));
        return chip;
    }

    private void mostrarErrorCobro(String mensaje) {
        lblErrorCobro.setText("⚠ " + mensaje);
        lblErrorCobro.setVisible(true);
        lblErrorCobro.setManaged(true);
    }

    private void mostrarAvisoCobro(String mensaje) {
        lblErrorCobro.getStyleClass().setAll("label", "form-success");
        lblErrorCobro.setText(mensaje);
        lblErrorCobro.setVisible(true);
        lblErrorCobro.setManaged(true);
    }

    private void ocultarErrorCobro() {
        lblErrorCobro.getStyleClass().setAll("label", "form-error");
        lblErrorCobro.setVisible(false);
        lblErrorCobro.setManaged(false);
    }

    private record DatosIniciales(List<Producto> productos, List<Categoria> categorias, Sucursal sucursal,
                                   boolean aplicaIva, String nombreCajero, LocalDateTime fechaHora) {
    }

    private record PedidoEnEspera(int numeroOrden, List<ItemOrden> articulos) {
    }
}
