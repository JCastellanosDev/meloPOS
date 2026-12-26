package mx.edu.utch.melo.service;

import mx.edu.utch.melo.dao.DetalleOrdenDAO;
import mx.edu.utch.melo.dao.OrdenDAO;
import mx.edu.utch.melo.dao.PagoDAO;
import mx.edu.utch.melo.dao.PersistenciaException;
import mx.edu.utch.melo.dao.ProductoDAO;
import mx.edu.utch.melo.db.TrabajoTransaccional;
import mx.edu.utch.melo.db.Transaccionador;
import mx.edu.utch.melo.model.ItemOrden;
import mx.edu.utch.melo.model.Orden;
import mx.edu.utch.melo.offline.OfflineOrdenQueue;
import mx.edu.utch.melo.offline.OrdenPendiente;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Modo Offline (ver VentaService.persistir): cuando MySQL no responde, la orden se encola
 * localmente (ver OfflineOrdenQueue) en vez de perderse. Escribe en la carpeta relativa fija de la
 * cola, no en un @TempDir -- limpia su propio archivo al terminar.
 */
class VentaServiceOfflineTest {

    /** Simula justo lo que ConexionDB.ejecutarEnTransaccion lanza cuando no puede abrir la
     * conexión (ver su Javadoc): PersistenciaException, nunca una excepción de negocio. */
    private static final Transaccionador FALLA_DE_CONEXION = new Transaccionador() {
        @Override
        public <T> T ejecutarEnTransaccion(TrabajoTransaccional<T> trabajo) {
            throw new PersistenciaException("No se pudo abrir la conexión para la transacción",
                    new SQLException("simulado: sin conexión"));
        }
    };

    private String idEncolado;

    @AfterEach
    void limpiar() throws IOException {
        if (idEncolado != null) {
            Files.deleteIfExists(Path.of("ordenes-pendientes", idEncolado + ".json"));
        }
    }

    /** Proxy que revienta si algún método llega a invocarse -- ninguno de los 4 DAO debería
     * tocarse: FALLA_DE_CONEXION lanza antes de que persistirEnMySql alcance a llamarlos. */
    private static <T> T inerte(Class<T> tipo) {
        return tipo.cast(Proxy.newProxyInstance(tipo.getClassLoader(), new Class<?>[]{tipo},
                (proxy, metodo, argumentos) -> {
                    throw new UnsupportedOperationException(
                            "no debía llamarse: " + tipo.getSimpleName() + "." + metodo.getName());
                }));
    }

    @Test
    void siMysqlNoRespondeLaOrdenSeEncolaLocalmenteYSeRegresaConSuId() {
        OfflineOrdenQueue cola = new OfflineOrdenQueue();
        VentaService service = new VentaService(
                inerte(OrdenDAO.class), inerte(DetalleOrdenDAO.class), inerte(ProductoDAO.class),
                inerte(PagoDAO.class), FALLA_DE_CONEXION, cola);
        List<ItemOrden> items = List.of(new ItemOrden(1, "Tacos", new BigDecimal("100.00"), 1));

        Orden creada = service.crearOrdenComedor(9, items, true);
        idEncolado = creada.getId();

        assertNotNull(creada.getId(), "la orden debe tener un UUID ya asignado aunque MySQL no respondiera");
        List<OrdenPendiente> pendientes = cola.listarPendientes();
        assertTrue(pendientes.stream().anyMatch(p -> p.orden().getId().equals(creada.getId())),
                "la orden debe quedar encolada localmente, no perderse");
    }

    @Test
    void reintentarPersistenciaPropagaLaFallaSiMysqlSigueSinResponder() {
        VentaService service = new VentaService(
                inerte(OrdenDAO.class), inerte(DetalleOrdenDAO.class), inerte(ProductoDAO.class),
                inerte(PagoDAO.class), FALLA_DE_CONEXION, new OfflineOrdenQueue());
        Orden orden = new Orden();
        orden.setId("orden-offline-1");

        org.junit.jupiter.api.Assertions.assertThrows(PersistenciaException.class,
                () -> service.reintentarPersistencia(orden, List.of()));
    }
}
