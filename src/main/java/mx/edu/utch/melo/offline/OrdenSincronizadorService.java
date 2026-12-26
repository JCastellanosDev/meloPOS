package mx.edu.utch.melo.offline;

import javafx.concurrent.ScheduledService;
import javafx.concurrent.Task;
import javafx.util.Duration;
import mx.edu.utch.melo.service.VentaService;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Cada 30s revisa {@link OfflineOrdenQueue} e intenta insertar en MySQL cada orden que quedó
 * pendiente (ver VentaService.persistir, Modo Offline). Se instancia y arranca en
 * HelloApplication (composition root) -- no es un Controller ni toca UI directamente, así que no
 * necesita Platform.runLater() aquí (eso le toca al Agente UI si algún día este servicio dispara
 * una actualización visual, p. ej. refrescar KitchenDisplay).
 */
public class OrdenSincronizadorService extends ScheduledService<Void> {

    private static final Logger LOG = Logger.getLogger(OrdenSincronizadorService.class.getName());
    private static final Duration PERIODO = Duration.seconds(30);

    private final OfflineOrdenQueue colaOffline;
    private final VentaService ventaService;

    public OrdenSincronizadorService(OfflineOrdenQueue colaOffline, VentaService ventaService) {
        this.colaOffline = colaOffline;
        this.ventaService = ventaService;
        setPeriod(PERIODO);
    }

    @Override
    protected Task<Void> createTask() {
        return new Task<>() {
            @Override
            protected Void call() {
                for (OrdenPendiente pendiente : colaOffline.listarPendientes()) {
                    sincronizarUna(pendiente);
                }
                return null;
            }
        };
    }

    /** Una orden a la vez, con su propio try-catch: si esta sigue sin poder sincronizarse (sin
     * conexión todavía, o cualquier otra falla), las demás pendientes del mismo ciclo no deben
     * quedar sin intentarse -- y el ciclo completo tampoco debe reventar el ScheduledService. */
    private void sincronizarUna(OrdenPendiente pendiente) {
        try {
            ventaService.reintentarPersistencia(pendiente.orden(), pendiente.items());
            colaOffline.eliminar(pendiente);
        } catch (RuntimeException todaviaNoSePudo) {
            LOG.log(Level.FINE, "La orden " + pendiente.orden().getId()
                    + " sigue sin poder sincronizarse -- se reintenta en el siguiente ciclo.", todaviaNoSePudo);
        }
    }
}
