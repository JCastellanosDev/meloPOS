package mx.edu.utch.melo.nav;

/** Registro único de las pantallas navegables de la app (fuente única de verdad para sus FXML). */
public enum Pantalla {

    LOGIN("Login.fxml"),
    DASHBOARD("Dashboard.fxml"),
    CUENTAS("Cuentas.fxml"),
    ORDENES("PaymentPortal.fxml"),
    MENU("MenuPOS.fxml"),
    COCINA("KitchenDisplay.fxml"),
    DOMICILIO("DeliveryView.fxml"),
    PEDIDOS("Pedidos.fxml"),
    MENU_PEDIDO("MenuPedido.fxml"),
    REPORTES("Reportes.fxml"),
    PERSONAL("Personal.fxml"),
    CLIENTES("Clientes.fxml"),
    INVENTARIO("Inventario.fxml"),
    CAJA("Caja.fxml"),
    AJUSTES("Ajustes.fxml"),
    CAMBIAR_USUARIO("CambiarUsuario.fxml"),
    SELECCIONAR_DESCUENTO("SeleccionarDescuento.fxml");

    private final String archivoFxml;

    Pantalla(String archivoFxml) {
        this.archivoFxml = archivoFxml;
    }

    public String getArchivoFxml() {
        return archivoFxml;
    }
}
