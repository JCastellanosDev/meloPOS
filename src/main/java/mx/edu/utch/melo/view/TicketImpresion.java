package mx.edu.utch.melo.view;

import javafx.geometry.Pos;
import javafx.print.PrinterJob;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import mx.edu.utch.melo.model.Orden;
import mx.edu.utch.melo.service.PagoService.DatosRecibo;
import mx.edu.utch.melo.service.PagoService.LineaRecibo;
import mx.edu.utch.melo.util.Dinero;
import mx.edu.utch.melo.util.Folio;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

/**
 * Ticket de venta para impresora térmica de 80 mm: en negro sobre blanco y sin la hoja de estilos
 * de la app, porque lo que se ve en pantalla (papel, sombra) no debe llegar a la impresora.
 * Es comprobante simple, no factura (ver CLAUDE.md, "Facturación").
 */
public final class TicketImpresion {

    /** 72 mm imprimibles, en puntos (1 pt = 1/72 in). */
    private static final double ANCHO_PUNTOS = 204;
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private TicketImpresion() {
    }

    public static VBox crear(DatosRecibo datos, BigDecimal cambio) {
        Orden orden = datos.orden();
        VBox ticket = new VBox(3);
        ticket.setPrefWidth(ANCHO_PUNTOS);
        ticket.setMaxWidth(ANCHO_PUNTOS);
        ticket.setStyle("-fx-background-color: white;");

        if (datos.sucursal() != null) {
            ticket.getChildren().add(centrado(datos.sucursal().getNombre(), 14, true));
            ticket.getChildren().add(centrado(datos.sucursal().getDireccionCompleta(), 8, false));
        }
        ticket.getChildren().add(centrado("Folio " + Folio.corto(orden.getId()), 11, true));
        if (orden.getFechaCreacion() != null) {
            ticket.getChildren().add(centrado(orden.getFechaCreacion().format(FORMATO_FECHA), 8, false));
        }
        if (datos.cajero() != null) {
            ticket.getChildren().add(centrado("Atendió: " + datos.cajero().getNombre(), 8, false));
        }
        ticket.getChildren().add(new Separator());

        for (LineaRecibo linea : datos.lineas()) {
            ticket.getChildren().add(fila(linea.cantidad() + " x " + linea.nombre(),
                    Dinero.formatear(linea.monto()), 9, false));
            if (linea.nota() != null && !linea.nota().isBlank()) {
                ticket.getChildren().add(texto("  " + linea.nota(), 8, false));
            }
        }
        ticket.getChildren().add(new Separator());

        ticket.getChildren().add(fila("Subtotal", Dinero.formatear(orden.getSubtotal()), 9, false));
        agregarSiHayMonto(ticket, "IVA", orden.getImpuestos());
        agregarSiHayMonto(ticket, "Envío", orden.getCostoEnvio());
        agregarSiHayMonto(ticket, "Descuento", orden.getMontoDescuento());
        ticket.getChildren().add(fila("Total", Dinero.formatear(orden.getTotal()), 12, true));
        if (cambio != null && cambio.signum() > 0) {
            ticket.getChildren().add(fila("Cambio", Dinero.formatear(cambio), 9, false));
        }
        ticket.getChildren().add(centrado("Gracias por su compra", 8, false));
        return ticket;
    }

    /** @return false si no hay impresora configurada o el trabajo no se completó. */
    public static boolean imprimir(Node ticket) {
        PrinterJob trabajo = PrinterJob.createPrinterJob();
        if (trabajo == null) {
            return false;
        }
        boolean impreso = trabajo.printPage(ticket);
        return impreso && trabajo.endJob();
    }

    private static void agregarSiHayMonto(VBox ticket, String etiqueta, BigDecimal monto) {
        if (monto != null && monto.signum() != 0) {
            ticket.getChildren().add(fila(etiqueta, Dinero.formatear(monto), 9, false));
        }
    }

    private static HBox fila(String izquierda, String derecha, double tamano, boolean negritas) {
        Label etiqueta = texto(izquierda, tamano, negritas);
        etiqueta.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(etiqueta, Priority.ALWAYS);
        Label monto = texto(derecha, tamano, negritas);
        monto.setMinWidth(Label.USE_PREF_SIZE);
        return new HBox(6, etiqueta, monto);
    }

    private static Label centrado(String contenido, double tamano, boolean negritas) {
        Label etiqueta = texto(contenido, tamano, negritas);
        etiqueta.setMaxWidth(Double.MAX_VALUE);
        etiqueta.setAlignment(Pos.CENTER);
        etiqueta.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        return etiqueta;
    }

    private static Label texto(String contenido, double tamano, boolean negritas) {
        Label etiqueta = new Label(contenido);
        etiqueta.setTextFill(Color.BLACK);
        etiqueta.setWrapText(true);
        etiqueta.setFont(Font.font("Barlow", negritas ? FontWeight.BOLD : FontWeight.NORMAL, tamano));
        return etiqueta;
    }
}
