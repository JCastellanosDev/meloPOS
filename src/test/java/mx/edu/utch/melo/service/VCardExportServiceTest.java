package mx.edu.utch.melo.service;

import mx.edu.utch.melo.model.Cliente;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VCardExportServiceTest {

    private final VCardExportService service = new VCardExportService();

    private static Cliente cliente(int id, String nombre, String telefono) {
        Cliente cliente = new Cliente();
        cliente.setId(id);
        cliente.setNombre(nombre);
        cliente.setTelefono(telefono);
        return cliente;
    }

    @Test
    void exportaUnClienteValido(@TempDir Path tempDir) throws IOException {
        File destino = tempDir.resolve("cliente.vcf").toFile();
        Cliente cliente = cliente(1, "José Pérez", "6141234567");

        VCardExportService.ResultadoExportacion resultado = service.exportar(List.of(cliente), destino);

        assertEquals(1, resultado.exportados());
        assertEquals(0, resultado.omitidos());
        String contenido = Files.readString(destino.toPath(), StandardCharsets.UTF_8);
        assertTrue(contenido.contains("FN:José Pérez"));
        assertTrue(contenido.contains("TEL;TYPE=CELL:+526141234567"));
    }

    @Test
    void clienteSinTelefonoSeOmiteYNoRompeLaExportacion(@TempDir Path tempDir) throws IOException {
        File destino = tempDir.resolve("clientes.vcf").toFile();
        Cliente conTelefono = cliente(1, "José Pérez", "6141234567");
        Cliente sinTelefono = cliente(2, "María López", null);

        VCardExportService.ResultadoExportacion resultado =
                service.exportar(List.of(conTelefono, sinTelefono), destino);

        assertEquals(1, resultado.exportados());
        assertEquals(1, resultado.omitidos());
        String contenido = Files.readString(destino.toPath(), StandardCharsets.UTF_8);
        assertTrue(contenido.contains("José Pérez"));
        assertFalse(contenido.contains("María López"));
    }

    @Test
    void clienteConTelefonoEnBlancoSeOmite(@TempDir Path tempDir) {
        File destino = tempDir.resolve("clientes.vcf").toFile();
        Cliente sinTelefono = cliente(1, "María López", "   ");

        VCardExportService.ResultadoExportacion resultado = service.exportar(List.of(sinTelefono), destino);

        assertEquals(0, resultado.exportados());
        assertEquals(1, resultado.omitidos());
        assertFalse(destino.exists());
    }

    @Test
    void variosClientesGeneranUnSoloArchivoConVariasTarjetas(@TempDir Path tempDir) throws IOException {
        File destino = tempDir.resolve("clientes.vcf").toFile();
        Cliente uno = cliente(1, "José Pérez", "6141234567");
        Cliente dos = cliente(2, "María López", "6149876543");

        VCardExportService.ResultadoExportacion resultado = service.exportar(List.of(uno, dos), destino);

        assertEquals(2, resultado.exportados());
        String contenido = Files.readString(destino.toPath(), StandardCharsets.UTF_8);
        assertEquals(2, contenido.split("BEGIN:VCARD").length - 1);
        assertEquals(2, contenido.split("END:VCARD").length - 1);
    }

    @Test
    void listaVaciaNoEscribeArchivo(@TempDir Path tempDir) {
        File destino = tempDir.resolve("clientes.vcf").toFile();

        VCardExportService.ResultadoExportacion resultado = service.exportar(List.of(), destino);

        assertEquals(0, resultado.exportados());
        assertEquals(0, resultado.omitidos());
        assertFalse(destino.exists());
    }

    @Test
    void clienteDuplicadoEnLaSeleccionSoloSeExportaUnaVez(@TempDir Path tempDir) throws IOException {
        File destino = tempDir.resolve("clientes.vcf").toFile();
        Cliente cliente = cliente(1, "José Pérez", "6141234567");

        VCardExportService.ResultadoExportacion resultado = service.exportar(List.of(cliente, cliente), destino);

        assertEquals(1, resultado.exportados());
        String contenido = Files.readString(destino.toPath(), StandardCharsets.UTF_8);
        assertEquals(1, contenido.split("BEGIN:VCARD").length - 1);
    }
}
