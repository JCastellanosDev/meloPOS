package mx.edu.utch.melo.offline;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import mx.edu.utch.melo.model.EstadoOrden;
import mx.edu.utch.melo.model.ItemOrden;
import mx.edu.utch.melo.model.Orden;
import mx.edu.utch.melo.model.TipoDescuento;
import mx.edu.utch.melo.model.TipoOrden;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Cola local de órdenes que no se pudieron guardar en MySQL (ver VentaService.persistir, Modo
 * Offline) -- un archivo JSON por orden, nombrado con su propio UUID, en una carpeta local fuera
 * del classpath (mismo espíritu que util.AlmacenImagenesProducto). Árbol JSON armado a mano con
 * Gson (JsonObject/JsonArray), no {@code Gson.fromJson(json, Clase)}: el proyecto ya usa ese mismo
 * estilo en geo/MapboxGeocodificador para no depender de acceso reflectivo a los campos (evita
 * tener que abrir el módulo a com.google.gson en module-info.java).
 */
public class OfflineOrdenQueue {

    private static final Path CARPETA = Path.of("ordenes-pendientes");

    /** Guarda la orden (ya con su UUID asignado) y sus artículos como un .json nuevo. */
    public void encolar(Orden orden, List<ItemOrden> items) {
        try {
            Files.createDirectories(CARPETA);
            Files.writeString(archivoDe(orden.getId()), serializar(orden, items), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo encolar la orden offline " + orden.getId(), e);
        }
    }

    /** Todas las órdenes encoladas todavía no sincronizadas. Carpeta inexistente = ninguna pendiente. */
    public List<OrdenPendiente> listarPendientes() {
        if (!Files.isDirectory(CARPETA)) {
            return List.of();
        }
        List<OrdenPendiente> resultado = new ArrayList<>();
        try (DirectoryStream<Path> archivos = Files.newDirectoryStream(CARPETA, "*.json")) {
            for (Path archivo : archivos) {
                resultado.add(leer(archivo));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo listar las órdenes pendientes de sincronizar", e);
        }
        return resultado;
    }

    /** Se llama una vez que {@code OrdenSincronizadorService} ya la insertó de verdad en MySQL. */
    public void eliminar(OrdenPendiente pendiente) {
        try {
            Files.deleteIfExists(pendiente.archivo());
        } catch (IOException e) {
            throw new UncheckedIOException(
                    "No se pudo eliminar el archivo de la orden ya sincronizada " + pendiente.orden().getId(), e);
        }
    }

    private Path archivoDe(String ordenId) {
        return CARPETA.resolve(ordenId + ".json");
    }

    private String serializar(Orden orden, List<ItemOrden> items) {
        JsonObject raiz = new JsonObject();
        raiz.addProperty("id", orden.getId());
        raiz.addProperty("tipoOrden", orden.getTipoOrden().name());
        agregarEnteroNulo(raiz, "mesaId", orden.getMesaId());
        raiz.addProperty("usuarioId", orden.getUsuarioId());
        agregarEnteroNulo(raiz, "clienteId", orden.getClienteId());
        agregarEnteroNulo(raiz, "turnoId", orden.getTurnoId());
        raiz.addProperty("estado", orden.getEstado().name());
        raiz.addProperty("subtotal", orden.getSubtotal().toPlainString());
        raiz.addProperty("impuestos", orden.getImpuestos().toPlainString());
        if (orden.getDistanciaKm() != null) {
            raiz.addProperty("distanciaKm", orden.getDistanciaKm().toPlainString());
        }
        raiz.addProperty("costoEnvio", orden.getCostoEnvio().toPlainString());
        if (orden.getTipoDescuento() != null) {
            raiz.addProperty("tipoDescuento", orden.getTipoDescuento().name());
        }
        raiz.addProperty("montoDescuento", orden.getMontoDescuento().toPlainString());
        raiz.addProperty("total", orden.getTotal().toPlainString());
        raiz.addProperty("fechaCreacion", orden.getFechaCreacion().toString());

        JsonArray articulos = new JsonArray();
        for (ItemOrden item : items) {
            JsonObject articulo = new JsonObject();
            articulo.addProperty("productoId", item.getProductoId());
            articulo.addProperty("nombre", item.getNombre());
            articulo.addProperty("precioUnitario", item.getPrecioUnitario().toPlainString());
            articulo.addProperty("cantidad", item.getCantidad());
            articulo.addProperty("nota", item.getNota());
            articulos.add(articulo);
        }
        raiz.add("articulos", articulos);
        return raiz.toString();
    }

    private void agregarEnteroNulo(JsonObject raiz, String campo, Integer valor) {
        if (valor != null) {
            raiz.addProperty(campo, valor);
        }
    }

    private OrdenPendiente leer(Path archivo) throws IOException {
        JsonObject raiz = JsonParser.parseString(Files.readString(archivo, StandardCharsets.UTF_8)).getAsJsonObject();

        Orden orden = new Orden();
        orden.setId(raiz.get("id").getAsString());
        orden.setTipoOrden(TipoOrden.valueOf(raiz.get("tipoOrden").getAsString()));
        orden.setMesaId(leerEnteroNulo(raiz, "mesaId"));
        orden.setUsuarioId(raiz.get("usuarioId").getAsInt());
        orden.setClienteId(leerEnteroNulo(raiz, "clienteId"));
        orden.setTurnoId(leerEnteroNulo(raiz, "turnoId"));
        orden.setEstado(EstadoOrden.valueOf(raiz.get("estado").getAsString()));
        orden.setSubtotal(new BigDecimal(raiz.get("subtotal").getAsString()));
        orden.setImpuestos(new BigDecimal(raiz.get("impuestos").getAsString()));
        orden.setDistanciaKm(raiz.has("distanciaKm") ? new BigDecimal(raiz.get("distanciaKm").getAsString()) : null);
        orden.setCostoEnvio(new BigDecimal(raiz.get("costoEnvio").getAsString()));
        orden.setTipoDescuento(raiz.has("tipoDescuento")
                ? TipoDescuento.valueOf(raiz.get("tipoDescuento").getAsString()) : null);
        orden.setMontoDescuento(new BigDecimal(raiz.get("montoDescuento").getAsString()));
        orden.setTotal(new BigDecimal(raiz.get("total").getAsString()));
        orden.setFechaCreacion(LocalDateTime.parse(raiz.get("fechaCreacion").getAsString()));

        List<ItemOrden> items = new ArrayList<>();
        for (JsonElement elemento : raiz.getAsJsonArray("articulos")) {
            JsonObject articulo = elemento.getAsJsonObject();
            ItemOrden item = new ItemOrden(
                    articulo.get("productoId").getAsInt(),
                    articulo.get("nombre").getAsString(),
                    new BigDecimal(articulo.get("precioUnitario").getAsString()),
                    articulo.get("cantidad").getAsInt());
            item.setNota(articulo.get("nota").getAsString());
            items.add(item);
        }
        return new OrdenPendiente(orden, items, archivo);
    }

    private Integer leerEnteroNulo(JsonObject raiz, String campo) {
        return raiz.has(campo) ? raiz.get(campo).getAsInt() : null;
    }
}
