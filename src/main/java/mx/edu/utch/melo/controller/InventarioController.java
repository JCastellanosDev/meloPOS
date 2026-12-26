package mx.edu.utch.melo.controller;

import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import mx.edu.utch.melo.service.ProductoService;
import mx.edu.utch.melo.view.Dialogos;
import java.math.BigDecimal;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import mx.edu.utch.melo.async.Async;
import mx.edu.utch.melo.dao.ProductoDAO;
import mx.edu.utch.melo.model.Producto;
import mx.edu.utch.melo.nav.Pantalla;
import mx.edu.utch.melo.sesion.SesionActual;
import mx.edu.utch.melo.view.EstadoVacioFactory;
import mx.edu.utch.melo.view.FilaEntidadFactory;

import java.util.List;

/** Vista de solo lectura: existencias de los productos de la sucursal activa, con alerta de stock bajo. */
public class InventarioController {

    @FXML
    private Label lblStockBajo;

    @FXML
    private VBox listaProductos;

    @FXML
    private SidebarController sidebarController;

    private final ProductoDAO productoDAO;
    private final ProductoService productoService;
    private final SesionActual sesion;

    public InventarioController(ProductoDAO productoDAO, ProductoService productoService, SesionActual sesion) {
        this.productoDAO = productoDAO;
        this.productoService = productoService;
        this.sesion = sesion;
    }

    @FXML
    void initialize() {
        sidebarController.activar(Pantalla.INVENTARIO);
        cargarInventario();
    }

    private void cargarInventario() {
        Async.ejecutar(
                () -> productoDAO.obtenerPorSucursal(sesion.getSucursalActivaId()),
                this::renderizarInventario,
                error -> mostrarErrorCarga()
        );
    }

    private void renderizarInventario(List<Producto> productos) {
        long conStockBajo = productos.stream().filter(Producto::tieneStockBajo).count();
        lblStockBajo.setText(conStockBajo + " con stock bajo");

        if (productos.isEmpty()) {
            mostrarMensaje("No hay productos registrados en esta sucursal.");
            return;
        }
        listaProductos.getChildren().setAll(productos.stream().map(this::construirFilaProducto).toList());
    }

    /** Ver auditoría UI/UX, "componentes a convertir en reutilizables": antes esta fila y la de
     * PersonalController se reconstruían por separado a mano con el mismo esqueleto. De paso
     * corrige un bug real de estilo -- ver FilaEntidadFactory y el aviso al inicio de styles.css:
     * el .add() anterior insertaba "badge badge-x" como un solo token de styleClass, que JavaFX
     * nunca separa en dos clases CSS, así que la insignia se veía sin fondo ni color. */
    private Node construirFilaProducto(Producto producto) {
        String existencias = producto.getCantidadDisponible() + " / mín. " + producto.getStockMinimo();
        boolean stockBajo = producto.tieneStockBajo();
        return FilaEntidadFactory.crear(
                null,
                producto.getNombre(),
                producto.isDisponible() ? "Disponible" : "No disponible",
                existencias,
                stockBajo ? "Stock Bajo" : "OK",
                stockBajo ? "badge badge-urgent" : "badge badge-success",
                construirBotonEditar(producto));
    }

    private Button construirBotonEditar(Producto producto) {
        Button btnEditar = new Button("Editar");
        btnEditar.getStyleClass().add("btn-card-action");
        btnEditar.setOnAction(evento -> onEditar(producto));
        return btnEditar;
    }

    private void onEditar(Producto producto) {
        TextField txtPrecio = new TextField(producto.getPrecio().toPlainString());
        TextField txtExistencias = new TextField(String.valueOf(producto.getCantidadDisponible()));
        TextField txtMinimo = new TextField(String.valueOf(producto.getStockMinimo()));
        CheckBox chkDisponible = new CheckBox("Disponible en el menú");
        chkDisponible.setSelected(producto.isDisponible());

        GridPane formulario = new GridPane();
        formulario.setHgap(12);
        formulario.setVgap(10);
        formulario.addRow(0, new Label("Precio"), txtPrecio);
        formulario.addRow(1, new Label("Existencias contadas"), txtExistencias);
        formulario.addRow(2, new Label("Stock mínimo"), txtMinimo);
        formulario.add(chkDisponible, 1, 3);

        ButtonType guardar = new ButtonType("Guardar cambios", ButtonBar.ButtonData.OK_DONE);
        Dialog<ButtonType> dialogo = new Dialog<>();
        dialogo.setTitle("Editar producto");
        dialogo.setHeaderText(producto.getNombre());
        dialogo.getDialogPane().setContent(formulario);
        dialogo.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, guardar);
        dialogo.getDialogPane().getStylesheets().add(getClass().getResource("styles.css").toExternalForm());

        if (dialogo.showAndWait().filter(guardar::equals).isEmpty()) {
            return;
        }
        BigDecimal precio;
        int existencias;
        int minimo;
        try {
            precio = new BigDecimal(txtPrecio.getText().trim());
            existencias = Integer.parseInt(txtExistencias.getText().trim());
            minimo = Integer.parseInt(txtMinimo.getText().trim());
        } catch (NumberFormatException e) {
            Dialogos.aviso("Datos no válidos", "Revisa que precio, existencias y mínimo sean números.");
            return;
        }
        boolean disponible = chkDisponible.isSelected();
        Async.ejecutar(
                () -> productoService.actualizarInventario(sesion.getUsuarioActivo().getRol(), producto, precio,
                        existencias, minimo, disponible),
                actualizado -> cargarInventario(),
                error -> {
                    Dialogos.aviso("No se guardó", error instanceof IllegalArgumentException
                            ? error.getMessage() : "Revisa la conexión con la base de datos.");
                    cargarInventario();
                }
        );
    }

    private void mostrarMensaje(String mensaje) {
        listaProductos.getChildren().setAll(EstadoVacioFactory.crear("mdi2b-box", mensaje, 400));
    }

    private void mostrarErrorCarga() {
        Label etiqueta = new Label("No se pudo cargar el inventario. Revisa la conexión con la base de datos.");
        etiqueta.getStyleClass().add("form-error");
        listaProductos.getChildren().setAll(etiqueta);
    }
}
