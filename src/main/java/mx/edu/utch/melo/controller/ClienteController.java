package mx.edu.utch.melo.controller;

import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import mx.edu.utch.melo.async.Async;
import mx.edu.utch.melo.dao.ClienteDAO;
import mx.edu.utch.melo.model.Cliente;
import mx.edu.utch.melo.nav.Pantalla;
import mx.edu.utch.melo.service.VCardExportService;
import mx.edu.utch.melo.service.VCardExportService.ResultadoExportacion;
import mx.edu.utch.melo.view.EstadoVacioFactory;
import org.kordamp.ikonli.javafx.FontIcon;

import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Lista de clientes (compartidos por toda la cadena, ver ClienteDAO) con exportación a vCard
 * (.vcf) -- individual, seleccionados o todos. La lectura es un catálogo plano sin regla de
 * negocio (mismo patrón que MenuPOSController -> ProductoDAO directo, ver melo-architecture); la
 * política de qué cliente califica para exportar vive en VCardExportService, no aquí.
 */
public class ClienteController {

    private static final Logger LOG = Logger.getLogger(ClienteController.class.getName());

    @FXML
    private VBox listaClientes;

    @FXML
    private Button btnExportarSeleccionados;

    @FXML
    private Button btnExportarTodos;

    @FXML
    private Label lblError;

    @FXML
    private Label lblExito;

    @FXML
    private SidebarController sidebarController;

    private final ClienteDAO clienteDAO;
    private final VCardExportService vcardExportService;

    /** Último resultado cargado de BD; la selección y "Exportar todos" operan sobre esta copia. */
    private List<Cliente> ultimosClientes = List.of();

    /** Ids de los clientes marcados con el CheckBox de su fila. */
    private final Set<Integer> seleccionados = new HashSet<>();

    public ClienteController(ClienteDAO clienteDAO, VCardExportService vcardExportService) {
        this.clienteDAO = clienteDAO;
        this.vcardExportService = vcardExportService;
    }

    @FXML
    void initialize() {
        sidebarController.activar(Pantalla.CLIENTES);
        btnExportarSeleccionados.setDisable(true);
        cargarClientes();
    }

    private void cargarClientes() {
        Async.ejecutar(
                clienteDAO::obtenerTodos,
                this::renderizarClientes,
                error -> mostrarErrorCarga()
        );
    }

    private void renderizarClientes(List<Cliente> clientes) {
        ultimosClientes = clientes;
        seleccionados.clear();
        actualizarBotonSeleccionados();
        if (clientes.isEmpty()) {
            listaClientes.getChildren().setAll(
                    EstadoVacioFactory.crear("mdi2c-contacts", "No hay clientes registrados todavía.", 700));
            return;
        }
        listaClientes.getChildren().setAll(clientes.stream().map(this::construirFilaCliente).toList());
    }

    private Node construirFilaCliente(Cliente cliente) {
        CheckBox marcar = new CheckBox();
        marcar.selectedProperty().addListener((observable, antes, marcado) -> {
            if (marcado) {
                seleccionados.add(cliente.getId());
            } else {
                seleccionados.remove(cliente.getId());
            }
            actualizarBotonSeleccionados();
        });

        Label lblNombre = new Label(cliente.getNombre());
        lblNombre.getStyleClass().add("text-body-strong");
        lblNombre.setWrapText(true);

        Label lblTelefono = new Label(cliente.getTelefono() == null ? "Sin teléfono" : cliente.getTelefono());
        lblTelefono.getStyleClass().add("text-muted");

        Label lblDireccion = new Label(cliente.getDireccion() == null ? "Sin dirección" : cliente.getDireccion());
        lblDireccion.getStyleClass().add("text-muted-sm");
        lblDireccion.setWrapText(true);
        HBox.setHgrow(lblDireccion, Priority.ALWAYS);

        VBox datos = new VBox(4, lblNombre, lblTelefono, lblDireccion);
        HBox.setHgrow(datos, Priority.ALWAYS);

        Button btnExportarUno = new Button();
        btnExportarUno.setGraphic(new FontIcon("mdi2c-card-account-phone-outline"));
        btnExportarUno.getStyleClass().add("icon-button");
        Tooltip.install(btnExportarUno, new Tooltip("Exportar contacto"));
        btnExportarUno.setOnAction(evento -> onExportarUno(cliente));

        HBox fila = new HBox(12, marcar, datos, btnExportarUno);
        fila.setAlignment(Pos.CENTER_LEFT);
        fila.getStyleClass().add("order-card");
        fila.setMaxWidth(Double.MAX_VALUE);
        return fila;
    }

    private void actualizarBotonSeleccionados() {
        btnExportarSeleccionados.setDisable(seleccionados.isEmpty());
    }

    private void onExportarUno(Cliente cliente) {
        File destino = elegirDestino(nombreArchivoSugerido(cliente.getNombre()));
        if (destino == null) {
            return;
        }
        exportarEnSegundoPlano(List.of(cliente), destino);
    }

    @FXML
    void onExportarSeleccionados() {
        List<Cliente> clientes = ultimosClientes.stream()
                .filter(cliente -> seleccionados.contains(cliente.getId()))
                .toList();
        if (clientes.isEmpty()) {
            return;
        }
        File destino = elegirDestino("meloPOS_clientes.vcf");
        if (destino == null) {
            return;
        }
        exportarEnSegundoPlano(clientes, destino);
    }

    @FXML
    void onExportarTodos() {
        if (ultimosClientes.isEmpty()) {
            return;
        }
        File destino = elegirDestino("meloPOS_clientes.vcf");
        if (destino == null) {
            return;
        }
        exportarEnSegundoPlano(ultimosClientes, destino);
    }

    private File elegirDestino(String nombreSugerido) {
        FileChooser selector = new FileChooser();
        selector.setTitle("Exportar contactos");
        selector.setInitialFileName(nombreSugerido);
        selector.getExtensionFilters().add(new FileChooser.ExtensionFilter("vCard", "*.vcf"));
        Window ventana = listaClientes.getScene() == null ? null : listaClientes.getScene().getWindow();
        return selector.showSaveDialog(ventana);
    }

    private void exportarEnSegundoPlano(List<Cliente> clientes, File destino) {
        ocultarMensajes();
        Async.ejecutar(
                () -> vcardExportService.exportar(clientes, destino),
                this::mostrarResultado,
                error -> {
                    LOG.log(Level.WARNING, "No se pudo exportar el archivo de contactos", error);
                    mostrarError("No se pudo exportar el archivo de contactos.");
                }
        );
    }

    private void mostrarResultado(ResultadoExportacion resultado) {
        StringBuilder mensaje = new StringBuilder();
        mensaje.append(resultado.exportados())
                .append(resultado.exportados() == 1 ? " contacto exportado correctamente." : " contactos exportados correctamente.");
        if (resultado.omitidos() > 0) {
            mensaje.append(" ").append(resultado.omitidos())
                    .append(resultado.omitidos() == 1
                            ? " cliente omitido por no tener teléfono válido."
                            : " clientes omitidos por no tener teléfono válido.");
        }
        if (resultado.exportados() == 0) {
            mostrarError(mensaje.toString());
        } else {
            mostrarExito(mensaje.toString());
        }
    }

    private void mostrarErrorCarga() {
        Label etiqueta = new Label("No se pudo cargar la lista de clientes. Revisa la conexión con la base de datos.");
        etiqueta.getStyleClass().add("form-error");
        listaClientes.getChildren().setAll(etiqueta);
    }

    private void mostrarError(String mensaje) {
        lblExito.setVisible(false);
        lblExito.setManaged(false);
        lblError.setText("⚠ " + mensaje);
        lblError.setVisible(true);
        lblError.setManaged(true);
    }

    private void mostrarExito(String mensaje) {
        lblError.setVisible(false);
        lblError.setManaged(false);
        lblExito.setText("✔ " + mensaje);
        lblExito.setVisible(true);
        lblExito.setManaged(true);
    }

    private void ocultarMensajes() {
        lblError.setVisible(false);
        lblError.setManaged(false);
        lblExito.setVisible(false);
        lblExito.setManaged(false);
    }

    /** Sanitiza el nombre del cliente para usarlo como nombre de archivo sugerido en el FileChooser. */
    private String nombreArchivoSugerido(String nombre) {
        String base = nombre == null ? "" : nombre.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
        if (base.isEmpty()) {
            base = "cliente";
        }
        return base + ".vcf";
    }
}
