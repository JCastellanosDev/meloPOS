package mx.edu.utch.melo.sesion;

import mx.edu.utch.melo.model.TipoDescuento;
import mx.edu.utch.melo.model.Usuario;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * Estado de la terminal mientras la app está abierta: quién la está
 * usando, y (si aplica) qué orden o qué cliente se está armando ahora
 * mismo en una pantalla antes de continuar en otra -- Navigator solo
 * sabe cambiar de pantalla, no pasar datos entre ellas, así que ese
 * estado en proceso viaja aquí en vez de como parámetro de navegación.
 *
 * Objeto normal (no singleton estático): se construye una vez en
 * HelloApplication y se inyecta a través de AppContext, igual que los DAO.
 *
 * Quién está usando la terminal: hoy no existe pantalla de login por
 * PIN, así que HelloApplication inicia sesión automáticamente con un
 * usuario semilla al arrancar (ver db/schema.sql) -- cuando exista
 * login real, {@link #iniciarSesion} se llama desde ahí en vez de
 * desde el arranque de la app.
 *
 * Concurrencia: estos campos se escriben en el hilo de FX y se leen
 * dentro de los {@code Supplier} pasados a {@link mx.edu.utch.melo.async.Async#ejecutar},
 * que corren en otro hilo. Hoy eso es seguro porque cada llamada a
 * {@code Async.ejecutar} crea un {@link Thread} nuevo y lo arranca con
 * {@code Thread.start()}, lo cual da happens-before de cualquier escritura
 * anterior en el hilo de FX hacia ese hilo nuevo. Los campos son
 * {@code volatile} para no depender únicamente de esa garantía implícita.
 * Si algún día {@code Async} deja de crear un hilo por tarea (por ejemplo,
 * al migrar a un {@code ExecutorService} con hilos reutilizados), esta
 * garantía deja de aplicar y hay que revisar esta clase de nuevo.
 */
public class SesionActual {

    private volatile Usuario usuarioActivo;
    private volatile String ordenEnProcesoId;
    private volatile Integer clienteEnProcesoId;
    private volatile BigDecimal distanciaKmEnProceso;
    private volatile TipoDescuento descuentoSeleccionadoEnProceso;
    private volatile String ordenAEditarId;

    public void iniciarSesion(Usuario usuario) {
        this.usuarioActivo = usuario;
    }

    /** Vacía la sesión y todo lo que estaba en proceso: el siguiente empleado no debe heredar nada. */
    public void cerrarSesion() {
        usuarioActivo = null;
        ordenEnProcesoId = null;
        clienteEnProcesoId = null;
        distanciaKmEnProceso = null;
        descuentoSeleccionadoEnProceso = null;
        ordenAEditarId = null;
    }

    public boolean haySesion() {
        return usuarioActivo != null;
    }

    public Usuario getUsuarioActivo() {
        if (usuarioActivo == null) {
            throw new IllegalStateException("No hay una sesión iniciada todavía.");
        }
        return usuarioActivo;
    }

    public int getSucursalActivaId() {
        return getUsuarioActivo().getSucursalId();
    }

    public void setOrdenEnProceso(String ordenId) {
        this.ordenEnProcesoId = ordenId;
    }

    public Optional<String> getOrdenEnProceso() {
        return Optional.ofNullable(ordenEnProcesoId);
    }

    /** Cliente para el que PedidosController está armando un pedido, antes de abrir MenuPedido (ver Pantalla.MENU_PEDIDO). */
    public void setClienteEnProceso(Integer clienteId) {
        this.clienteEnProcesoId = clienteId;
    }

    public Optional<Integer> getClienteEnProceso() {
        return Optional.ofNullable(clienteEnProcesoId);
    }

    /** Distancia real calculada en Pedidos (ver PedidosController.onUbicar), null si no se calculó ninguna ruta. */
    public void setDistanciaKmEnProceso(BigDecimal distanciaKm) {
        this.distanciaKmEnProceso = distanciaKm;
    }

    public Optional<BigDecimal> getDistanciaKmEnProceso() {
        return Optional.ofNullable(distanciaKmEnProceso);
    }

    /**
     * Categoría elegida en la ventana emergente de Descuento (ver Pantalla.SELECCIONAR_DESCUENTO,
     * SeleccionarDescuentoController) antes de volver a la ventana de Cobrar, que la recoge cuando
     * recupera el foco (ver PaymentPortalController). Mismo patrón que clienteEnProceso/
     * distanciaKmEnProceso: una pantalla que abre una ventana emergente necesita enterarse de qué
     * decidió ahí, y Navigator no pasa datos entre pantallas por sí mismo.
     */
    public void setDescuentoSeleccionado(TipoDescuento tipo) {
        this.descuentoSeleccionadoEnProceso = tipo;
    }

    /** Regresa la categoría elegida y limpia el estado -- para no volver a procesarla dos veces. */
    public Optional<TipoDescuento> consumirDescuentoSeleccionado() {
        TipoDescuento valor = descuentoSeleccionadoEnProceso;
        descuentoSeleccionadoEnProceso = null;
        return Optional.ofNullable(valor);
    }

    /**
     * Orden de DOMICILIO ya existente que DeliveryController quiere reabrir en MenuPedido para
     * agregar más artículos (ver Pantalla.MENU_PEDIDO, VentaService.agregarArticulos); null/ausente
     * en MenuPedidoController.initialize() significa "arma una orden nueva", el comportamiento de
     * siempre.
     */
    public void setOrdenAEditar(String ordenId) {
        this.ordenAEditarId = ordenId;
    }

    /**
     * Regresa la orden a editar y limpia el estado -- mismo motivo que consumirDescuentoSeleccionado:
     * una apertura posterior de MenuPedido para un pedido nuevo (ver PedidosController.abrirMenuPedido)
     * no debe heredar por accidente el modo edición de una apertura anterior.
     */
    public Optional<String> consumirOrdenAEditar() {
        String valor = ordenAEditarId;
        ordenAEditarId = null;
        return Optional.ofNullable(valor);
    }
}
