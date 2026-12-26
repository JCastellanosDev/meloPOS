package mx.edu.utch.melo.service;

import mx.edu.utch.melo.dao.DetalleOrdenDAO;
import mx.edu.utch.melo.dao.OrdenDAO;
import mx.edu.utch.melo.dao.PagoDAO;
import mx.edu.utch.melo.dao.PersistenciaException;
import mx.edu.utch.melo.dao.ProductoDAO;
import mx.edu.utch.melo.db.Transaccionador;
import mx.edu.utch.melo.model.DetalleOrden;
import mx.edu.utch.melo.model.EstadoOrden;
import mx.edu.utch.melo.model.ItemOrden;
import mx.edu.utch.melo.model.Orden;
import mx.edu.utch.melo.model.Pago;
import mx.edu.utch.melo.model.Rol;
import mx.edu.utch.melo.model.TipoOrden;
import mx.edu.utch.melo.offline.OfflineOrdenQueue;
import mx.edu.utch.melo.security.Auditoria;
import mx.edu.utch.melo.security.ControlAcceso;
import mx.edu.utch.melo.util.Totales;

import java.math.BigDecimal;
import java.sql.Connection;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Creación de órdenes: cálculo de totales, armado de la orden y su detalle. Antes vivía
 * duplicado casi idéntico en MenuPOSController.crearOrden y MenuPedidoController.crearOrdenDomicilio
 * (ver auditoría de Fase 1); el canal cambia el estado inicial y si hay envío (ver CLAUDE.md,
 * sección "Flujo de un pedido"): comedor se cobra antes de preparar, domicilio al entregar.
 *
 * Crear la orden y sus líneas de detalle es una sola operación lógica ("Registrar venta", ver
 * auditoría de Fase 4) -- {@link #persistir} corre ambos pasos en una sola transacción: si falla
 * a media inserción de detalles, se revierte todo (nunca queda una orden con solo parte de sus
 * artículos guardados).
 *
 * Descontar inventario es parte de esa misma operación lógica (ver CLAUDE.md, "Inventario" --
 * hasta ahora nadie descontaba cantidad_disponible al vender): cada artículo vendido descuenta su
 * stock dentro de la MISMA transacción que crea la orden y su detalle, vía
 * {@link ProductoDAO#descontarStock(int, int, Connection)}. Postura elegida (no había una regla de
 * negocio previa en CLAUDE.md/código sobre qué hacer con stock insuficiente): la venta se RECHAZA
 * por completo (rollback, ver StockInsuficienteException) si algún artículo dejaría
 * cantidad_disponible negativo -- es el comportamiento estándar de un POS con inventario real, y
 * consistente con que el negocio ya pidió alertas de stock bajo (Producto.tieneStockBajo) en vez
 * de tratar el inventario como un simple contador informativo. No se agrega aquí un "modo
 * permisivo" que deje vender en negativo -- si el negocio lo pide explícitamente, es un cambio de
 * diseño aparte, no una opción silenciosa.
 */
public class VentaService {

    private static final Logger LOG = Logger.getLogger(VentaService.class.getName());

    private final OrdenDAO ordenDAO;
    private final DetalleOrdenDAO detalleOrdenDAO;
    private final ProductoDAO productoDAO;
    private final PagoDAO pagoDAO;
    private final Transaccionador transaccionador;
    private final OfflineOrdenQueue colaOffline;

    public VentaService(OrdenDAO ordenDAO, DetalleOrdenDAO detalleOrdenDAO, ProductoDAO productoDAO,
                         PagoDAO pagoDAO, Transaccionador transaccionador) {
        this(ordenDAO, detalleOrdenDAO, productoDAO, pagoDAO, transaccionador, new OfflineOrdenQueue());
    }

    /** Constructor completo (ver Modo Offline): {@code colaOffline} es donde queda encolada una
     * orden cuando {@link #persistir} no puede escribir en MySQL (ver ese método). El constructor
     * de 5 parámetros sigue existiendo para no obligar a todo el código/tests ya escrito contra
     * VentaService a conocer la cola -- construye una real por su cuenta. */
    public VentaService(OrdenDAO ordenDAO, DetalleOrdenDAO detalleOrdenDAO, ProductoDAO productoDAO,
                         PagoDAO pagoDAO, Transaccionador transaccionador, OfflineOrdenQueue colaOffline) {
        this.ordenDAO = ordenDAO;
        this.detalleOrdenDAO = detalleOrdenDAO;
        this.productoDAO = productoDAO;
        this.pagoDAO = pagoDAO;
        this.transaccionador = transaccionador;
        this.colaOffline = colaOffline;
    }

    /** Orden para comer en el local: se cobra antes de preparar, por eso queda PENDIENTE (ver PaymentPortalController). */
    public Orden crearOrdenComedor(int usuarioId, List<ItemOrden> items, boolean cobrarIva) {
        return crearOrdenMostrador(TipoOrden.COMEDOR, usuarioId, items, cobrarIva);
    }

    /** Comedor y para llevar comparten flujo: se cobran antes de preparar (ver CLAUDE.md). */
    public Orden crearOrdenMostrador(TipoOrden tipo, int usuarioId, List<ItemOrden> items, boolean cobrarIva) {
        if (tipo != TipoOrden.COMEDOR && tipo != TipoOrden.PARA_LLEVAR) {
            throw new IllegalArgumentException("Canal no válido para el mostrador: " + tipo);
        }
        validarItems(items);
        TotalesOrden totales = calcularTotales(items, cobrarIva, BigDecimal.ZERO);
        Orden orden = nuevaOrden(tipo, usuarioId, null, EstadoOrden.PENDIENTE,
                totales, null, BigDecimal.ZERO);
        return persistir(orden, items);
    }

    /**
     * Pedido a domicilio o para recoger: se cobra al entregar/recoger, por eso entra directo a
     * EN_PREPARACION (sin pasar por cobro). Sin ruta calculada (distanciaKm null -- el mesero no
     * presionó "Ubicar" en Pedidos, ver PedidosController.onUbicar) no hay forma de cobrar un envío
     * real, así que la orden se registra como PARA_RECOGER en vez de DOMICILIO: el cliente pasa por
     * ella, no se le entrega en una dirección. costoEnvio ya viene en 0 en ese caso
     * (Sucursal.calcularCostoEnvio es null-safe), esto solo decide el canal correcto.
     */
    public Orden crearOrdenDomicilio(int usuarioId, Integer clienteId, List<ItemOrden> items, boolean cobrarIva,
                                      BigDecimal distanciaKm, BigDecimal costoEnvio) {
        validarItems(items);
        TotalesOrden totales = calcularTotales(items, cobrarIva, costoEnvio);
        TipoOrden tipo = distanciaKm == null ? TipoOrden.PARA_RECOGER : TipoOrden.DOMICILIO;
        Orden orden = nuevaOrden(tipo, usuarioId, clienteId, EstadoOrden.EN_PREPARACION,
                totales, distanciaKm, costoEnvio);
        return persistir(orden, items);
    }

    /**
     * Los Controllers actuales ya evitan cobrar/mandar a cocina con el carrito vacío (ver
     * MenuPOSController.onCobrarCuenta, MenuPedidoController.onMandarCocina), pero esa guarda vive
     * en la UI -- el Service no debe confiar en que todo llamador futuro (otro Controller, una
     * prueba, una API) la repita. Sin esto, una orden vacía se podría persistir con
     * subtotal/total en cero y cero filas en detalle_orden (ver auditoría de Fase 7, "orden sin
     * detalle").
     */
    private void validarItems(List<ItemOrden> items) {
        if (items.isEmpty()) {
            throw new IllegalArgumentException("No se puede crear una orden sin artículos.");
        }
    }

    private TotalesOrden calcularTotales(List<ItemOrden> items, boolean cobrarIva, BigDecimal costoEnvio) {
        BigDecimal subtotal = Totales.subtotal(items);
        BigDecimal impuestos = Totales.iva(subtotal, cobrarIva);
        BigDecimal total = Totales.total(subtotal, cobrarIva).add(costoEnvio);
        return new TotalesOrden(subtotal, impuestos, total);
    }

    private Orden nuevaOrden(TipoOrden tipo, int usuarioId, Integer clienteId, EstadoOrden estado,
                              TotalesOrden totales, BigDecimal distanciaKm, BigDecimal costoEnvio) {
        Orden orden = new Orden();
        // Se genera aquí, no en el DAO (ver Modo Offline): así la orden ya tiene un id estable
        // incluso si MySQL no está disponible y persistir() la termina encolando localmente en
        // vez de insertarla -- el Controller que llama a crearOrdenComedor/crearOrdenDomicilio
        // recibe el mismo tipo de resultado utilizable en los dos casos.
        orden.setId(UUID.randomUUID().toString());
        orden.setTipoOrden(tipo);
        orden.setMesaId(null);
        orden.setUsuarioId(usuarioId);
        orden.setClienteId(clienteId);
        orden.setTurnoId(null);
        orden.setEstado(estado);
        orden.setSubtotal(totales.subtotal());
        orden.setImpuestos(totales.impuestos());
        orden.setDistanciaKm(distanciaKm);
        orden.setCostoEnvio(costoEnvio);
        orden.setTotal(totales.total());
        orden.setFechaCreacion(LocalDateTime.now());
        return orden;
    }

    /**
     * Agrega artículos a una orden de DOMICILIO ya existente (ver DeliveryController: botón
     * "Agregar" en una tarjeta de pedido activo) -- el mesero/cajero reabre el mismo menú que
     * armó el pedido original y sigue agregando encima, sin crear una segunda orden. Inserta un
     * DetalleOrden por artículo nuevo y recalcula subtotal/impuestos/total sobre TODOS los
     * artículos de la orden (los que ya tenía + los nuevos, leídos de vuelta dentro de la misma
     * transacción) -- el envío (costoEnvio/distanciaKm) no se toca: ya se fijó al crear la orden
     * (ver CLAUDE.md, domicilios) y agregar comida no cambia la ruta ni la distancia.
     */
    public Orden agregarArticulos(String ordenId, List<ItemOrden> nuevosItems, boolean cobrarIva) {
        if (nuevosItems.isEmpty()) {
            throw new IllegalArgumentException("No se puede agregar una lista de artículos vacía.");
        }
        return transaccionador.ejecutarEnTransaccion(conexion -> {
            Orden orden = ordenDAO.obtenerPorId(ordenId, conexion).orElseThrow();
            for (ItemOrden item : nuevosItems) {
                DetalleOrden detalle = new DetalleOrden();
                detalle.setOrdenId(ordenId);
                detalle.setProductoId(item.getProductoId());
                detalle.setCantidad(item.getCantidad());
                detalle.setPrecioUnitario(item.getPrecioUnitario());
                detalle.setNota(item.getNota().isBlank() ? null : item.getNota());
                detalleOrdenDAO.crear(detalle, conexion);
                // Solo los artículos NUEVOS descuentan aquí -- los que ya tenía la orden se
                // descontaron cuando se crearon originalmente (ver persistir).
                descontarStock(item.getProductoId(), item.getCantidad(), conexion);
            }

            List<ItemOrden> todosLosArticulos = detalleOrdenDAO.obtenerPorOrden(ordenId, conexion).stream()
                    .map(detalle -> new ItemOrden(detalle.getProductoId(), "", detalle.getPrecioUnitario(), detalle.getCantidad()))
                    .toList();
            BigDecimal subtotal = Totales.subtotal(todosLosArticulos);
            orden.setSubtotal(subtotal);
            orden.setImpuestos(Totales.iva(subtotal, cobrarIva));
            orden.setTotal(Totales.total(subtotal, cobrarIva).add(orden.getCostoEnvio()));
            ordenDAO.actualizar(orden, conexion);
            return orden;
        });
    }

    /**
     * Crea la orden + su detalle en una sola transacción (ver Javadoc de la clase). Modo Offline:
     * si MySQL no responde, {@code transaccionador.ejecutarEnTransaccion} termina lanzando
     * {@link PersistenciaException} (ver ConexionDB#ejecutarEnTransaccion -- es la señal específica
     * de "falla de conexión/persistencia", distinta de una regla de negocio como
     * {@link StockInsuficienteException}, que es su propio RuntimeException y por eso nunca cae en
     * este catch). En vez de perder la venta, la orden ya armada (con su UUID ya asignado, ver
     * {@link #nuevaOrden}) se encola localmente (ver {@link OfflineOrdenQueue}) y se regresa igual
     * al Controller -- el mesero/cajero puede seguir operando, {@code OrdenSincronizadorService} la
     * reintenta más tarde (ver {@link #reintentarPersistencia}).
     */
    private Orden persistir(Orden orden, List<ItemOrden> items) {
        try {
            return persistirEnMySql(orden, items);
        } catch (PersistenciaException fallaDeConexion) {
            LOG.log(Level.WARNING, "No se pudo guardar la orden " + orden.getId()
                    + " en MySQL -- se encola localmente para sincronizar después.", fallaDeConexion);
            colaOffline.encolar(orden, items);
            return orden;
        }
    }

    private Orden persistirEnMySql(Orden orden, List<ItemOrden> items) {
        return transaccionador.ejecutarEnTransaccion(conexion -> {
            Orden creada = ordenDAO.crear(orden, conexion);
            for (ItemOrden item : items) {
                DetalleOrden detalle = new DetalleOrden();
                detalle.setOrdenId(creada.getId());
                detalle.setProductoId(item.getProductoId());
                detalle.setCantidad(item.getCantidad());
                detalle.setPrecioUnitario(item.getPrecioUnitario());
                detalle.setNota(item.getNota().isBlank() ? null : item.getNota());
                detalleOrdenDAO.crear(detalle, conexion);
                descontarStock(item.getProductoId(), item.getCantidad(), conexion);
            }
            return creada;
        });
    }

    /**
     * Reintenta insertar en MySQL una orden que quedó encolada offline (ver {@link OfflineOrdenQueue},
     * llamado por {@code OrdenSincronizadorService} cada 30s) -- pasa por el MISMO camino
     * transaccional que una orden creada en línea ({@link #persistirEnMySql}), incluyendo el
     * descuento de stock: una orden offline nunca descontó stock en MySQL (no había conexión al
     * crearse), así que ese descuento se aplica hasta ahora, en el momento real de la sincronización.
     * Deja que {@link PersistenciaException} se propague tal cual si MySQL sigue sin responder --
     * el sincronizador decide qué hacer con eso (reintentar en el siguiente ciclo, no reventar).
     */
    public Orden reintentarPersistencia(Orden orden, List<ItemOrden> items) {
        return persistirEnMySql(orden, items);
    }

    /**
     * Descuenta el stock vendido dentro de la transacción abierta. Si no alcanza el stock, lanza
     * {@link StockInsuficienteException}: al ser un RuntimeException dentro de
     * {@code ejecutarEnTransaccion}, ConexionDB hace rollback de TODO (orden + detalle ya
     * insertados en esta misma transacción) antes de relanzarla -- no queda ni la orden ni sus
     * líneas de detalle a medias.
     */
    private void descontarStock(int productoId, int cantidad, Connection conexion) {
        boolean descontado = productoDAO.descontarStock(productoId, cantidad, conexion);
        if (!descontado) {
            throw new StockInsuficienteException(productoId, cantidad);
        }
    }

    /**
     * Cancela una orden: la pasa a {@code CANCELADA} y restaura el stock de cada artículo de su
     * detalle, en la misma transacción -- mismo patrón que {@link #persistir} (transacción única
     * para el cambio de estado + el efecto en inventario, ver el Javadoc de la clase).
     *
     * <p><b>Estados válidos de origen</b>: PENDIENTE, EN_PREPARACION, LISTA -- cualquier orden que
     * todavía no se pagó ni se entregó/cerró. {@code PAGADA} y {@code ENTREGADA} quedan fuera a
     * propósito: cancelar una venta ya cobrada requeriría devolver dinero (reembolso), un flujo de
     * negocio distinto que esta operación explícitamente NO resuelve (ver CLAUDE.md: la división de
     * pago entre métodos ni siquiera está implementada todavía como para soportar un reembolso
     * real). {@code CANCELADA} tampoco es válida como origen -- evita doble cancelación (y doble
     * restauración de stock). {@link OrdenDAO#cancelar} hace esta comprobación de forma atómica
     * dentro del propio {@code UPDATE} (no lee el estado primero y decide después en Java, lo que
     * sería una condición de carrera entre dos cancelaciones concurrentes de la misma orden).</p>
     *
     * <p><b>Bug real encontrado y corregido (auditoría de esta sesión)</b>: el estado por sí solo
     * NO basta para saber si una orden ya se cobró. {@link PagoService#estadoTrasPago} manda
     * COMEDOR/PARA_LLEVAR a {@code EN_PREPARACION} al pagar (no a {@code PAGADA} -- ese valor del
     * enum nunca se usa en la práctica hoy), así que una orden COMEDOR/PARA_LLEVAR YA PAGADA se ve
     * exactamente igual, por estado, que una orden DOMICILIO/PARA_RECOGER que todavía NO se ha
     * cobrado (ambas en {@code EN_PREPARACION}) -- ambas están en la lista de "estados válidos de
     * origen" de arriba. Sin una comprobación aparte, esto permitía cancelar (y restaurar stock de)
     * una orden ya cobrada sin revertir ni un solo {@code Pago}: dinero cobrado, pedido cancelado,
     * inventario de vuelta, sin ningún rastro de la inconsistencia. Por eso, antes de tocar el
     * estado, esta operación verifica que la orden no tenga ya ningún {@link Pago} registrado
     * ({@link PagoDAO#obtenerPorOrden(int)}) -- si tiene alguno, se rechaza con
     * {@link OrdenYaPagadaException}, sin importar en qué {@code EstadoOrden} esté.</p>
     *
     * <p><b>Sobre el stock que se restaura</b>: asume que la orden en verdad descontó su stock al
     * crearse (ver {@link #descontarStock}) -- cierto para toda orden creada por este Service, ya
     * que {@link #productoDAO} es una dependencia obligatoria del único constructor.</p>
     *
     * @throws OrdenNoEncontradaException si no existe una orden con ese id.
     * @throws OrdenYaPagadaException si la orden ya tiene al menos un {@link Pago} registrado,
     *         sin importar su {@code EstadoOrden} actual (ver el bug documentado arriba).
     * @throws CancelacionInvalidaException si la orden existe pero su estado actual no permite
     *         cancelar (ya {@code PAGADA}, {@code ENTREGADA} o {@code CANCELADA}).
     */
    public Orden cancelarOrden(Rol rolSolicitante, String ordenId) {
        ControlAcceso.exigirRol(rolSolicitante, "cancelar una orden",
                Rol.MESERO, Rol.CAJERO, Rol.ADMINISTRADOR);
        // Lectura fuera de la transacción a propósito, mismo patrón que el chequeo de turno abierto
        // en PagoService.registrarPagos: solo decide si se debe rechazar la cancelación, no es algo
        // que deba revertirse si el resto de la operación falla.
        if (!pagoDAO.obtenerPorOrden(ordenId).isEmpty()) {
            throw new OrdenYaPagadaException(ordenId);
        }
        Orden cancelada = transaccionador.ejecutarEnTransaccion(conexion -> {
            boolean actualizada = ordenDAO.cancelar(ordenId, conexion);
            if (!actualizada) {
                Orden existente = ordenDAO.obtenerPorId(ordenId, conexion).orElse(null);
                if (existente == null) {
                    throw new OrdenNoEncontradaException(ordenId);
                }
                throw new CancelacionInvalidaException(ordenId, existente.getEstado());
            }
            for (DetalleOrden detalle : detalleOrdenDAO.obtenerPorOrden(ordenId, conexion)) {
                restaurarStock(detalle.getProductoId(), detalle.getCantidad(), conexion);
            }
            return ordenDAO.obtenerPorId(ordenId, conexion).orElseThrow();
        });
        Auditoria.registrar(rolSolicitante, "cancelación de orden", "ordenId=" + ordenId);
        return cancelada;
    }

    private void restaurarStock(int productoId, int cantidad, Connection conexion) {
        productoDAO.restaurarStock(productoId, cantidad, conexion);
    }

    private record TotalesOrden(BigDecimal subtotal, BigDecimal impuestos, BigDecimal total) {
    }

    /**
     * Se lanza dentro de una transacción de venta cuando un artículo no tiene stock suficiente
     * (ver {@link #descontarStock}) -- revierte toda la venta (orden + detalle + cualquier otro
     * descuento de stock ya aplicado en la misma transacción), no solo el artículo que falló.
     */
    public static class StockInsuficienteException extends RuntimeException {
        public StockInsuficienteException(int productoId, int cantidadSolicitada) {
            super("No hay suficiente stock del producto " + productoId + " para vender "
                    + cantidadSolicitada + " unidades.");
        }
    }

    /** Se lanza al intentar cancelar una orden que no existe. */
    public static class OrdenNoEncontradaException extends RuntimeException {
        public OrdenNoEncontradaException(String ordenId) {
            super("No existe una orden con id " + ordenId + ".");
        }
    }

    /**
     * Se lanza al intentar cancelar una orden que ya tiene al menos un {@link Pago} registrado --
     * ver el Javadoc de {@link #cancelarOrden} para el bug real que esto corrige: el
     * {@code EstadoOrden} por sí solo no distingue "todavía no se cobra" de "ya se cobró" para
     * COMEDOR/PARA_LLEVAR, porque ambos casos pueden estar en {@code EN_PREPARACION}.
     */
    public static class OrdenYaPagadaException extends RuntimeException {
        public OrdenYaPagadaException(String ordenId) {
            super("No se puede cancelar la orden " + ordenId + ": ya tiene un pago registrado "
                    + "(cancelar una venta ya cobrada requiere un flujo de reembolso, no implementado).");
        }
    }

    /**
     * Se lanza al intentar cancelar una orden cuyo estado actual no lo permite -- ya está
     * {@code CANCELADA} (evita doble cancelación) o ya avanzó a {@code PAGADA}/{@code ENTREGADA}
     * (cancelar una venta ya cobrada necesita un flujo de reembolso aparte, no esta operación; ver
     * Javadoc de {@link #cancelarOrden}).
     */
    public static class CancelacionInvalidaException extends RuntimeException {
        public CancelacionInvalidaException(String ordenId, EstadoOrden estadoActual) {
            super("No se puede cancelar la orden " + ordenId + ": su estado actual es " + estadoActual
                    + " (solo se puede cancelar desde PENDIENTE, EN_PREPARACION o LISTA).");
        }
    }
}
