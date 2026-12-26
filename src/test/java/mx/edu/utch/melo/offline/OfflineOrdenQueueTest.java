package mx.edu.utch.melo.offline;

import mx.edu.utch.melo.model.EstadoOrden;
import mx.edu.utch.melo.model.ItemOrden;
import mx.edu.utch.melo.model.Orden;
import mx.edu.utch.melo.model.TipoDescuento;
import mx.edu.utch.melo.model.TipoOrden;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** La cola escribe en una carpeta relativa fija (ver OfflineOrdenQueue), no en un @TempDir -- cada
 * prueba limpia su propio archivo al terminar para no dejar basura en el repo entre corridas. */
class OfflineOrdenQueueTest {

    private final OfflineOrdenQueue cola = new OfflineOrdenQueue();
    private String ultimoIdUsado;

    @AfterEach
    void limpiar() throws IOException {
        if (ultimoIdUsado != null) {
            Files.deleteIfExists(Path.of("ordenes-pendientes", ultimoIdUsado + ".json"));
        }
    }

    private Orden ordenDeEjemplo() {
        Orden orden = new Orden();
        orden.setId(UUID.randomUUID().toString());
        ultimoIdUsado = orden.getId();
        orden.setTipoOrden(TipoOrden.COMEDOR);
        orden.setUsuarioId(9);
        orden.setEstado(EstadoOrden.PENDIENTE);
        orden.setSubtotal(new BigDecimal("320.00"));
        orden.setImpuestos(new BigDecimal("51.20"));
        orden.setCostoEnvio(BigDecimal.ZERO);
        orden.setTotal(new BigDecimal("371.20"));
        orden.setFechaCreacion(LocalDateTime.of(2026, 8, 18, 20, 30, 0));
        return orden;
    }

    @Test
    void encolarYListarPendientesRecuperaLaOrdenConSusArticulos() {
        Orden orden = ordenDeEjemplo();
        ItemOrden item = new ItemOrden(1, "Tacos al Pastor", new BigDecimal("145.00"), 2);
        item.setNota("sin cebolla");

        cola.encolar(orden, List.of(item));
        List<OrdenPendiente> pendientes = cola.listarPendientes();

        OrdenPendiente encontrada = pendientes.stream()
                .filter(p -> p.orden().getId().equals(orden.getId()))
                .findFirst().orElseThrow();
        assertEquals(TipoOrden.COMEDOR, encontrada.orden().getTipoOrden());
        assertEquals(9, encontrada.orden().getUsuarioId());
        assertEquals(0, new BigDecimal("371.20").compareTo(encontrada.orden().getTotal()));
        assertEquals(1, encontrada.items().size());
        assertEquals(1, encontrada.items().get(0).getProductoId());
        assertEquals("Tacos al Pastor", encontrada.items().get(0).getNombre());
        assertEquals(2, encontrada.items().get(0).getCantidad());
        assertEquals("sin cebolla", encontrada.items().get(0).getNota());
    }

    @Test
    void eliminarQuitaLaOrdenDeLasPendientes() {
        Orden orden = ordenDeEjemplo();
        cola.encolar(orden, List.of(new ItemOrden(1, "Tacos", new BigDecimal("100.00"), 1)));
        OrdenPendiente pendiente = cola.listarPendientes().stream()
                .filter(p -> p.orden().getId().equals(orden.getId()))
                .findFirst().orElseThrow();

        cola.eliminar(pendiente);

        assertTrue(cola.listarPendientes().stream().noneMatch(p -> p.orden().getId().equals(orden.getId())));
    }

    @Test
    void camposNulablesSeConservanComoNulosAlReleer() {
        Orden orden = ordenDeEjemplo();
        orden.setDistanciaKm(null);
        orden.setTipoDescuento(null);

        cola.encolar(orden, List.of(new ItemOrden(1, "Tacos", new BigDecimal("100.00"), 1)));
        OrdenPendiente encontrada = cola.listarPendientes().stream()
                .filter(p -> p.orden().getId().equals(orden.getId()))
                .findFirst().orElseThrow();

        assertNull(encontrada.orden().getDistanciaKm());
        assertNull(encontrada.orden().getTipoDescuento());
    }

    @Test
    void camposDeDomicilioSeConservanAlReleer() {
        Orden orden = ordenDeEjemplo();
        orden.setTipoOrden(TipoOrden.DOMICILIO);
        orden.setClienteId(55);
        orden.setDistanciaKm(new BigDecimal("4.2"));
        orden.setCostoEnvio(new BigDecimal("50.00"));
        orden.setTipoDescuento(TipoDescuento.PROMOCION);
        orden.setMontoDescuento(new BigDecimal("10.00"));

        cola.encolar(orden, List.of(new ItemOrden(1, "Tacos", new BigDecimal("100.00"), 1)));
        OrdenPendiente encontrada = cola.listarPendientes().stream()
                .filter(p -> p.orden().getId().equals(orden.getId()))
                .findFirst().orElseThrow();

        assertEquals(TipoOrden.DOMICILIO, encontrada.orden().getTipoOrden());
        assertEquals(55, encontrada.orden().getClienteId());
        assertEquals(0, new BigDecimal("4.2").compareTo(encontrada.orden().getDistanciaKm()));
        assertEquals(0, new BigDecimal("50.00").compareTo(encontrada.orden().getCostoEnvio()));
        assertEquals(TipoDescuento.PROMOCION, encontrada.orden().getTipoDescuento());
        assertEquals(0, new BigDecimal("10.00").compareTo(encontrada.orden().getMontoDescuento()));
    }
}
