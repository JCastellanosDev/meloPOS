package mx.edu.utch.melo.service;

import mx.edu.utch.melo.model.Cliente;
import mx.edu.utch.melo.util.TelefonoUtil;
import mx.edu.utch.melo.vcard.VCard;
import mx.edu.utch.melo.vcard.VCardGenerator;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Exporta clientes a un archivo .vcf (vCard 3.0, ver VCardGenerator). Aquí vive la política de
 * negocio de la exportación -- qué cliente califica y cuáles se omiten -- no en el Controller ni
 * en el DAO (ver CLAUDE.md / melo-architecture).
 */
public class VCardExportService {

    /**
     * Exporta la lista de clientes al archivo indicado. Clientes duplicados (mismo id, puede pasar
     * si la selección en UI los repite) cuentan una sola vez. Un cliente sin teléfono válido (ver
     * TelefonoUtil.esValido) se omite en vez de generar una tarjeta vacía o abortar toda la
     * exportación -- se refleja en {@link ResultadoExportacion#omitidos()}. Si ningún cliente
     * califica, no se escribe ningún archivo (evita dejar un .vcf vacío en disco).
     */
    public ResultadoExportacion exportar(List<Cliente> clientes, File destino) {
        Map<Integer, Cliente> unicos = new LinkedHashMap<>();
        for (Cliente cliente : clientes) {
            unicos.putIfAbsent(cliente.getId(), cliente);
        }

        List<VCard> vcards = new ArrayList<>();
        int omitidos = 0;
        for (Cliente cliente : unicos.values()) {
            String telefono = TelefonoUtil.paraVCard(cliente.getTelefono());
            if (telefono == null) {
                omitidos++;
                continue;
            }
            vcards.add(new VCard(cliente.getNombre(), telefono, cliente.getDireccion(), cliente.getNotas()));
        }

        if (!vcards.isEmpty()) {
            escribir(destino, VCardGenerator.generar(vcards));
        }
        return new ResultadoExportacion(vcards.size(), omitidos);
    }

    private void escribir(File destino, String contenido) {
        try {
            Files.writeString(destino.toPath(), contenido, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo escribir el archivo de contactos: " + destino.getName(), e);
        }
    }

    public record ResultadoExportacion(int exportados, int omitidos) {
    }
}
